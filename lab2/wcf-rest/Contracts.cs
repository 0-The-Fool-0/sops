using System;
using System.Collections.Generic;
using System.Runtime.Serialization;
using System.ServiceModel;
using System.ServiceModel.Web;

namespace RosterWcf
{
    [DataContract]
    public class Player
    {
        [DataMember(Name="playerid", Order=1)] public string PlayerId { get; set; }
        [DataMember(Name="jersey", Order=2)] public int Jersey { get; set; }
        [DataMember(Name="fname", Order=3)] public string FName { get; set; }
        [DataMember(Name="sname", Order=4)] public string SName { get; set; }
        [DataMember(Name="position", Order=5)] public string Position { get; set; }
        [DataMember(Name="birthday", Order=6)] public string Birthday { get; set; }
        [DataMember(Name="weight", Order=7)] public int Weight { get; set; }
        [DataMember(Name="height", Order=8)] public int Height { get; set; }
        [DataMember(Name="birthcity", Order=9)] public string BirthCity { get; set; }
        [DataMember(Name="birthstate", Order=10)] public string BirthState { get; set; }
    }

    [DataContract]
    public class UpdateRequest
    {
        [DataMember(Name="birthYear")] public int BirthYear { get; set; }
        [DataMember(Name="birthCity")] public string BirthCity { get; set; }
        [DataMember(Name="birthState")] public string BirthState { get; set; }
        [DataMember(Name="position")] public string Position { get; set; }
        [DataMember(Name="fromYear")] public int? FromYear { get; set; }
        [DataMember(Name="toYear")] public int? ToYear { get; set; }
    }

    [ServiceContract]
    public interface IRosterService
    {
        [OperationContract, WebGet(UriTemplate="/positions", ResponseFormat=WebMessageFormat.Json)]
        List<string> Positions();

        [OperationContract, WebGet(UriTemplate="/roster?position={position}&from={fromYear}&to={toYear}", ResponseFormat=WebMessageFormat.Json)]
        List<Player> Roster(string position, string fromYear, string toYear);

        [OperationContract, WebInvoke(Method="PUT", UriTemplate="/roster/{id}", RequestFormat=WebMessageFormat.Json, ResponseFormat=WebMessageFormat.Json)]
        Player Update(string id, UpdateRequest request);
    }
}
