using System;
using System.ServiceModel;
using System.ServiceModel.Description;
using System.Threading;
using RosterWcf;

class Program
{
    static void Main()
    {
        var rest = new Uri("http://localhost:8091/RosterService.svc");
        var soap = new Uri("http://localhost:8092/RosterService.svc");
        using (var web = new ServiceHost(typeof(RosterService), rest))
        using (var xml = new ServiceHost(typeof(RosterService), soap))
        {
            var endpoint = web.AddServiceEndpoint(typeof(IRosterService), new WebHttpBinding(), "");
            endpoint.Behaviors.Add(new WebHttpBehavior());
            xml.Description.Behaviors.Add(new ServiceMetadataBehavior { HttpGetEnabled = true });
            xml.AddServiceEndpoint(typeof(IRosterService), new BasicHttpBinding(), "soap");
            web.Open();
            xml.Open();
            Console.WriteLine($"REST {rest}   WSDL {soap}?wsdl");
            Thread.Sleep(Timeout.Infinite);
        }
    }
}
