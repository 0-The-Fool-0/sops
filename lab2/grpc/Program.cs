using RosterGrpc.Services;
using Microsoft.AspNetCore.Server.Kestrel.Core;

var builder = WebApplication.CreateBuilder(args);
var port = int.TryParse(Environment.GetEnvironmentVariable("PORT"), out var configuredPort) ? configuredPort : 5080;
builder.WebHost.ConfigureKestrel(options =>
{
    if (Environment.GetEnvironmentVariable("ROSTER_LOCAL_ONLY") == "1")
        options.ListenLocalhost(port, listen => listen.Protocols = HttpProtocols.Http2);
    else
        options.ListenAnyIP(port, listen => listen.Protocols = HttpProtocols.Http2);
});
builder.Services.AddGrpc();
builder.Services.AddGrpcReflection();
var app = builder.Build();
app.MapGrpcService<RosterGrpcService>();
app.MapGrpcReflectionService();
app.Run();
