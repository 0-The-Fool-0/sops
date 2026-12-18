using System;
using System.Collections.Generic;
using System.Net;
using System.ServiceModel;
using System.ServiceModel.Web;
using System.Globalization;
using Npgsql;

namespace RosterWcf
{
    [ServiceBehavior(InstanceContextMode=InstanceContextMode.PerCall)]
    public class RosterService : IRosterService
    {
        private static string ConnectionString
        {
            get
            {
                var value = Environment.GetEnvironmentVariable("DATABASE_URL");
                if (String.IsNullOrWhiteSpace(value)) throw new InvalidOperationException("Задайте DATABASE_URL для удалённого PostgreSQL.");
                Uri uri;
                if (Uri.TryCreate(value, UriKind.Absolute, out uri) && (uri.Scheme == "postgres" || uri.Scheme == "postgresql"))
                {
                    var userInfo = uri.UserInfo.Split(new[] { ':' }, 2);
                    var builder = new NpgsqlConnectionStringBuilder
                    {
                        Host=uri.Host, Port=uri.Port < 0 ? 5432 : uri.Port,
                        Database=Uri.UnescapeDataString(uri.AbsolutePath.Trim('/')), Username=Uri.UnescapeDataString(userInfo[0]),
                        Password=userInfo.Length > 1 ? Uri.UnescapeDataString(userInfo[1]) : "",
                        SslMode=SslMode.Require
                    };
                    return builder.ConnectionString;
                }
                return new NpgsqlConnectionStringBuilder(value).ConnectionString;
            }
        }

        public List<string> Positions()
        {
            using (var db = new NpgsqlConnection(ConnectionString))
            {
                db.Open();
                using (var cmd = new NpgsqlCommand("SELECT DISTINCT position FROM roster WHERE position <> '' ORDER BY position", db))
                using (var reader = cmd.ExecuteReader())
                {
                    var result = new List<string>();
                    while (reader.Read()) result.Add(reader.GetString(0));
                    return result;
                }
            }
        }

        private sealed class RequestError : Exception
        {
            public HttpStatusCode Status { get; }
            public RequestError(string message, HttpStatusCode status) : base(message) { Status = status; }
        }

        private static T Execute<T>(Func<T> action) where T : class
        {
            try { return action(); }
            catch (RequestError error)
            {
                var web = WebOperationContext.Current;
                if (web == null || OperationContext.Current.IncomingMessageVersion.Envelope != EnvelopeVersion.None)
                    throw new FaultException(error.Message);

                web.OutgoingResponse.StatusCode = error.Status;
                return null;
            }
        }

        public List<Player> Roster(string position, string fromYear, string toYear)
            => Execute(() => Query(position, fromYear, toYear));

        private static List<Player> Query(string position, string fromYear, string toYear)
        {
            var from = ParseYear(fromYear); var to = ParseYear(toYear);
            ValidateRange(from, to);
            using (var db = new NpgsqlConnection(ConnectionString))
            {
                db.Open();
                using (var cmd = new NpgsqlCommand(@"SELECT playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate
                    FROM roster WHERE (@position = '' OR position = @position) AND (@from IS NULL OR EXTRACT(YEAR FROM birthday)::int >= @from)
                    AND (@to IS NULL OR EXTRACT(YEAR FROM birthday)::int <= @to) ORDER BY playerid", db))
                {
                    cmd.Parameters.AddWithValue("position", position ?? "");
                    cmd.Parameters.Add("from", NpgsqlTypes.NpgsqlDbType.Integer).Value = (object)from ?? DBNull.Value;
                    cmd.Parameters.Add("to", NpgsqlTypes.NpgsqlDbType.Integer).Value = (object)to ?? DBNull.Value;
                    using (var reader = cmd.ExecuteReader())
                    {
                        var result = new List<Player>();
                        while (reader.Read()) result.Add(ReadPlayer(reader));
                        return result;
                    }
                }
            }
        }

        public Player Update(string id, UpdateRequest request)
            => Execute(() => Save(id, request));

        private static Player Save(string id, UpdateRequest request)
        {
            if (request == null || request.BirthYear < 1800 || request.BirthYear > 2100 || String.IsNullOrWhiteSpace(request.BirthCity) || String.IsNullOrWhiteSpace(request.BirthState))
                throw new RequestError("Некорректные данные изменения", HttpStatusCode.BadRequest);
            if ((request.FromYear.HasValue && (request.FromYear < 1800 || request.FromYear > 2100)) ||
                (request.ToYear.HasValue && (request.ToYear < 1800 || request.ToYear > 2100)))
                throw new RequestError("Некорректный год фильтра", HttpStatusCode.BadRequest);
            ValidateRange(request.FromYear, request.ToYear);
            using (var db = new NpgsqlConnection(ConnectionString))
            {
                db.Open();
                using (var tx = db.BeginTransaction())
                {
                    Player old;
                    using (var cmd = new NpgsqlCommand("SELECT playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate FROM roster WHERE playerid=@id FOR UPDATE", db, tx))
                    {
                        cmd.Parameters.AddWithValue("id", id);
                        using (var reader = cmd.ExecuteReader())
                        {
                            if (!reader.Read()) throw new RequestError("Запись не найдена", HttpStatusCode.NotFound);
                            old = ReadPlayer(reader);
                        }
                    }
                    if (!Matches(old, request)) throw new RequestError("Исходная запись больше не соответствует фильтру", HttpStatusCode.Conflict);
                    var oldDate = BirthDate(old);
                    var editedDate = new DateTime(request.BirthYear, oldDate.Month, Math.Min(oldDate.Day, DateTime.DaysInMonth(request.BirthYear, oldDate.Month)), 0,0,0,DateTimeKind.Utc);
                    var edited = new Player { PlayerId=old.PlayerId, Jersey=old.Jersey, FName=old.FName, SName=old.SName, Position=old.Position,
                        Birthday=editedDate.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", CultureInfo.InvariantCulture),
                        Weight=old.Weight, Height=old.Height, BirthCity=request.BirthCity.Trim(), BirthState=request.BirthState.Trim() };
                    if (!Matches(edited, request)) throw new RequestError("После изменения запись не соответствует фильтру", (HttpStatusCode)422);
                    using (var cmd = new NpgsqlCommand("UPDATE roster SET birthday=@birthday, birthcity=@city, birthstate=@state WHERE playerid=@id", db, tx))
                    {
                        cmd.Parameters.Add("birthday", NpgsqlTypes.NpgsqlDbType.Date).Value = editedDate.Date; cmd.Parameters.AddWithValue("city", edited.BirthCity);
                        cmd.Parameters.AddWithValue("state", edited.BirthState); cmd.Parameters.AddWithValue("id", id); cmd.ExecuteNonQuery();
                    }
                    tx.Commit();
                    return edited;
                }
            }
        }

        private static Player ReadPlayer(Npgsql.NpgsqlDataReader r) { return new Player { PlayerId=r.GetString(0), Jersey=r.GetInt32(1), FName=r.GetString(2), SName=r.GetString(3), Position=r.GetString(4), Birthday=DateTime.SpecifyKind(r.GetDateTime(5), DateTimeKind.Utc).ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", CultureInfo.InvariantCulture), Weight=r.GetInt32(6), Height=r.GetInt32(7), BirthCity=r.GetString(8), BirthState=r.GetString(9) }; }
        private static DateTime BirthDate(Player p) { return DateTime.Parse(p.Birthday, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal | DateTimeStyles.AdjustToUniversal); }
        private static int? ParseYear(string value) { if (String.IsNullOrWhiteSpace(value)) return null; int year; if (!Int32.TryParse(value, out year) || year < 1800 || year > 2100) throw new RequestError("Некорректный год фильтра", HttpStatusCode.BadRequest); return year; }
        private static void ValidateRange(int? from, int? to) { if (from.HasValue && to.HasValue && from.Value > to.Value) throw new RequestError("Некорректный диапазон лет", HttpStatusCode.BadRequest); }
        private static bool Matches(Player p, UpdateRequest f) { var year = BirthDate(p).Year; return (String.IsNullOrEmpty(f.Position) || p.Position == f.Position) && (!f.FromYear.HasValue || year >= f.FromYear.Value) && (!f.ToYear.HasValue || year <= f.ToYear.Value); }
    }
}
