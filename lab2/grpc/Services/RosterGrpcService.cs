using Grpc.Core;
using Npgsql;
using RosterGrpc;

namespace RosterGrpc.Services;

public sealed class RosterGrpcService : Roster.RosterBase
{
    private readonly string _connectionString;

    public RosterGrpcService(IConfiguration configuration)
    {
        var raw = Environment.GetEnvironmentVariable("DATABASE_URL") ?? configuration.GetConnectionString("Roster");
        if (string.IsNullOrWhiteSpace(raw)) throw new InvalidOperationException("Задайте DATABASE_URL для удалённого PostgreSQL.");
        _connectionString = ToConnectionString(raw);
    }

    private static string ToConnectionString(string raw)
    {
        if (!Uri.TryCreate(raw, UriKind.Absolute, out var uri) || (uri.Scheme != "postgres" && uri.Scheme != "postgresql"))
            return new NpgsqlConnectionStringBuilder(raw).ConnectionString;
        var credentials = uri.UserInfo.Split(':', 2);
        return new NpgsqlConnectionStringBuilder
        {
            Host = uri.Host, Port = uri.Port < 0 ? 5432 : uri.Port,
            Database = Uri.UnescapeDataString(uri.AbsolutePath.Trim('/')), Username = Uri.UnescapeDataString(credentials[0]),
            Password = credentials.Length > 1 ? Uri.UnescapeDataString(credentials[1]) : "",
            SslMode = SslMode.Require
        }.ConnectionString;
    }

    public override async Task<PositionList> GetPositions(Empty request, ServerCallContext context)
    {
        await using var db = new NpgsqlConnection(_connectionString);
        await db.OpenAsync(context.CancellationToken);
        await using var cmd = new NpgsqlCommand("SELECT DISTINCT position FROM roster WHERE position <> '' ORDER BY position", db);
        await using var reader = await cmd.ExecuteReaderAsync(context.CancellationToken);
        var reply = new PositionList();
        while (await reader.ReadAsync(context.CancellationToken)) reply.Positions.Add(reader.GetString(0));
        return reply;
    }

    public override async Task<PlayerList> GetRoster(RosterQuery request, ServerCallContext context)
    {
        ValidateRange(request.FromYear, request.ToYear);
        await using var db = new NpgsqlConnection(_connectionString);
        await db.OpenAsync(context.CancellationToken);
        await using var cmd = new NpgsqlCommand(@"SELECT playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate
            FROM roster WHERE (@position = '' OR position = @position) AND (@from IS NULL OR EXTRACT(YEAR FROM birthday)::int >= @from)
            AND (@to IS NULL OR EXTRACT(YEAR FROM birthday)::int <= @to) ORDER BY playerid", db);
        cmd.Parameters.AddWithValue("position", request.Position);
        cmd.Parameters.Add("from", NpgsqlTypes.NpgsqlDbType.Integer).Value = request.FromYear == 0 ? (object)DBNull.Value : request.FromYear;
        cmd.Parameters.Add("to", NpgsqlTypes.NpgsqlDbType.Integer).Value = request.ToYear == 0 ? (object)DBNull.Value : request.ToYear;
        await using var reader = await cmd.ExecuteReaderAsync(context.CancellationToken);
        var reply = new PlayerList();
        while (await reader.ReadAsync(context.CancellationToken)) reply.Players.Add(ReadPlayer(reader));
        return reply;
    }

    public override async Task<Player> UpdatePlayer(UpdateRequest request, ServerCallContext context)
    {
        if (request.BirthYear is < 1800 or > 2100 || string.IsNullOrWhiteSpace(request.BirthCity) || string.IsNullOrWhiteSpace(request.BirthState))
            throw new RpcException(new Status(StatusCode.InvalidArgument, "Некорректные данные изменения"));
        ValidateRange(request.FromYear, request.ToYear);
        await using var db = new NpgsqlConnection(_connectionString);
        await db.OpenAsync(context.CancellationToken);
        await using var tx = await db.BeginTransactionAsync(context.CancellationToken);
        PlayerRow old;
        await using (var cmd = new NpgsqlCommand("SELECT playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate FROM roster WHERE playerid=@id FOR UPDATE", db, tx))
        {
            cmd.Parameters.AddWithValue("id", request.PlayerId);
            await using var reader = await cmd.ExecuteReaderAsync(context.CancellationToken);
            if (!await reader.ReadAsync(context.CancellationToken)) throw new RpcException(new Status(StatusCode.NotFound, "Запись не найдена"));
            old = ReadRow(reader);
        }
        if (!Matches(old, request)) throw new RpcException(new Status(StatusCode.FailedPrecondition, "Исходная запись больше не соответствует фильтру"));
        var birthday = new DateTime(request.BirthYear, old.Birthday.Month, Math.Min(old.Birthday.Day, DateTime.DaysInMonth(request.BirthYear, old.Birthday.Month)));
        var updated = old with { Birthday = birthday, BirthCity = request.BirthCity.Trim(), BirthState = request.BirthState.Trim() };
        if (!Matches(updated, request)) throw new RpcException(new Status(StatusCode.FailedPrecondition, "После изменения запись не соответствует фильтру"));
        await using (var cmd = new NpgsqlCommand("UPDATE roster SET birthday=@birthday, birthcity=@city, birthstate=@state WHERE playerid=@id", db, tx))
        {
            cmd.Parameters.Add("birthday", NpgsqlTypes.NpgsqlDbType.Date).Value = updated.Birthday.Date; cmd.Parameters.AddWithValue("city", updated.BirthCity);
            cmd.Parameters.AddWithValue("state", updated.BirthState); cmd.Parameters.AddWithValue("id", updated.PlayerId);
            await cmd.ExecuteNonQueryAsync(context.CancellationToken);
        }
        await tx.CommitAsync(context.CancellationToken);
        return ToMessage(updated);
    }

    private static void ValidateRange(int from, int to)
    {
        if ((from != 0 && (from < 1800 || from > 2100)) || (to != 0 && (to < 1800 || to > 2100)) || (from != 0 && to != 0 && from > to))
            throw new RpcException(new Status(StatusCode.InvalidArgument, "Некорректный диапазон лет"));
    }
    private static bool Matches(PlayerRow p, UpdateRequest q) => (string.IsNullOrEmpty(q.Position) || p.Position == q.Position) && (q.FromYear == 0 || p.Birthday.Year >= q.FromYear) && (q.ToYear == 0 || p.Birthday.Year <= q.ToYear);
    private static PlayerRow ReadRow(NpgsqlDataReader r) => new(r.GetString(0), r.GetInt32(1), r.GetString(2), r.GetString(3), r.GetString(4), r.GetDateTime(5), r.GetInt32(6), r.GetInt32(7), r.GetString(8), r.GetString(9));
    private static Player ReadPlayer(NpgsqlDataReader r) => ToMessage(ReadRow(r));
    private static Player ToMessage(PlayerRow p) => new() { PlayerId=p.PlayerId, Jersey=p.Jersey, FirstName=p.FName, LastName=p.SName, Position=p.Position, Birthday=p.Birthday.ToString("O"), Weight=p.Weight, Height=p.Height, BirthCity=p.BirthCity, BirthState=p.BirthState };
    private sealed record PlayerRow(string PlayerId, int Jersey, string FName, string SName, string Position, DateTime Birthday, int Weight, int Height, string BirthCity, string BirthState);
}
