using Grpc.Core;
using Grpc.Net.Client;
using RosterGrpc;

var builder = WebApplication.CreateBuilder(args);
var address = builder.Configuration["ROSTER_GRPC_URL"] ?? "http://localhost:5080";
builder.Services.AddSingleton(_ => GrpcChannel.ForAddress(address));
builder.Services.AddSingleton(sp => new Roster.RosterClient(sp.GetRequiredService<GrpcChannel>()));
var app = builder.Build();

app.Use(async (ctx, next) =>
{
    try { await next(); }
    catch (RpcException ex) when (!ctx.Response.HasStarted)
    {
        ctx.Response.StatusCode = ex.StatusCode switch
        {
            StatusCode.InvalidArgument => 400,
            StatusCode.NotFound => 404,
            StatusCode.FailedPrecondition => 409,
            StatusCode.Unavailable => 503,
            _ => 500
        };
        await ctx.Response.WriteAsync(ctx.Response.StatusCode < 500 ? ex.Status.Detail : "Служба игроков недоступна.");
    }
});
app.UseDefaultFiles();
app.UseStaticFiles();
var wcf = builder.Configuration["ROSTER_WCF_URL"];
if (!string.IsNullOrWhiteSpace(wcf))
{
    using var http = new HttpClient { BaseAddress = new Uri(wcf.TrimEnd('/') + "/") };
    app.MapGet("/api/positions", (HttpContext ctx) => Forward(ctx, http, "positions"));
    app.MapGet("/api/roster", (HttpContext ctx) => Forward(ctx, http, "roster" + ctx.Request.QueryString));
    app.MapPut("/api/roster/{id}", (string id, HttpContext ctx) =>
        Forward(ctx, http, "roster/" + Uri.EscapeDataString(id)));
    app.Run();
    return;
}

app.MapGet("/api/positions", async (Roster.RosterClient service, CancellationToken ct) =>
    (await service.GetPositionsAsync(new Empty(), cancellationToken: ct)).Positions.ToArray());
app.MapGet("/api/roster", async (string? position, int? from, int? to, Roster.RosterClient service, CancellationToken ct) =>
{
    var result = await service.GetRosterAsync(new RosterQuery {
        Position = position ?? "", FromYear = from ?? 0, ToYear = to ?? 0
    }, cancellationToken: ct);
    return result.Players.Select(View);
});
app.MapPut("/api/roster/{id}", async (string id, Edit edit, Roster.RosterClient service, CancellationToken ct) =>
{
    var updated = await service.UpdatePlayerAsync(new UpdateRequest {
        PlayerId = id, BirthYear = edit.BirthYear, BirthCity = edit.BirthCity ?? "",
        BirthState = edit.BirthState ?? "", Position = edit.Position ?? "",
        FromYear = edit.FromYear ?? 0, ToYear = edit.ToYear ?? 0
    }, cancellationToken: ct);
    return View(updated);
});
app.Run();

static async Task Forward(HttpContext ctx, HttpClient http, string path)
{
    using var request = new HttpRequestMessage(new HttpMethod(ctx.Request.Method), path);
    if (HttpMethods.IsPut(ctx.Request.Method))
    {
        using var buffer = new MemoryStream();
        await ctx.Request.Body.CopyToAsync(buffer, ctx.RequestAborted);
        request.Content = new ByteArrayContent(buffer.ToArray());
        request.Content.Headers.ContentType = new("application/json");
    }
    using var response = await http.SendAsync(request, ctx.RequestAborted);
    ctx.Response.StatusCode = (int)response.StatusCode;
    ctx.Response.ContentType = "application/json";
    await response.Content.CopyToAsync(ctx.Response.Body, ctx.RequestAborted);
}

static object View(Player player) => new {
    playerid = player.PlayerId, player.Jersey, fname = player.FirstName, sname = player.LastName,
    player.Position, player.Birthday, player.Weight, player.Height,
    birthcity = player.BirthCity, birthstate = player.BirthState
};

record Edit(int BirthYear, string? BirthCity, string? BirthState, string? Position, int? FromYear, int? ToYear);
