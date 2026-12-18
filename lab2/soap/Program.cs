using System;
using RosterSoapClient;

var address = args.Length > 0 ? args[0] : "http://localhost:8092/RosterService.svc/soap";
var client = new RosterServiceClient(RosterServiceClient.EndpointConfiguration.BasicHttpBinding_IRosterService, address);
try
{
    var positions = await client.PositionsAsync();
    Console.WriteLine(string.Join(", ", positions.Body.PositionsResult));
    var roster = await client.RosterAsync("", "", "");
    Console.WriteLine($"Игроков: {roster.Body.RosterResult.Length}");
    await client.CloseAsync();
}
catch
{
    client.Abort();
    throw;
}
