using System.Globalization;

CultureInfo.DefaultThreadCurrentCulture = CultureInfo.InvariantCulture;
var builder = WebApplication.CreateBuilder(args);
builder.Services.AddRazorPages();
builder.Services.AddHttpClient("catalog", client =>
{
    client.BaseAddress = new Uri("http://127.0.0.1:15102/api/catalog/");
    client.Timeout = TimeSpan.FromSeconds(10);
});
var app = builder.Build();
app.UseStaticFiles();
app.MapRazorPages();
app.Run();
