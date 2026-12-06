param(
    [Parameter(Mandatory=$true)][string]$DatabasePath,
    [string]$OutputPath = ".\roster.csv"
)

$ErrorActionPreference = "Stop"
$fullPath = (Resolve-Path $DatabasePath).Path
$connection = $null
foreach ($provider in @("Microsoft.ACE.OLEDB.16.0", "Microsoft.ACE.OLEDB.12.0")) {
    try {
        $connection = [System.Data.OleDb.OleDbConnection]::new("Provider=$provider;Data Source=$fullPath;Persist Security Info=False;")
        $connection.Open()
        break
    } catch {
        if ($connection) { $connection.Dispose(); $connection = $null }
    }
}
if (-not $connection) {
    throw "Не найден Microsoft Access Database Engine (ACE OLEDB 16.0/12.0). Установите его в разрядности, совпадающей с PowerShell, или экспортируйте таблицу Roster в CSV через Access."
}

try {
    $command = $connection.CreateCommand()
    $command.CommandText = "SELECT playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate FROM [Roster]"
    $reader = $command.ExecuteReader()
    $rows = [System.Collections.Generic.List[object]]::new()
    while ($reader.Read()) {
        $rows.Add([pscustomobject]@{
            playerid = [string]$reader["playerid"]
            jersey = [int]$reader["jersey"]
            fname = [string]$reader["fname"]
            sname = [string]$reader["sname"]
            position = [string]$reader["position"]
            birthday = ([datetime]$reader["birthday"]).ToString("yyyy-MM-dd")
            weight = [int]$reader["weight"]
            height = [int]$reader["height"]
            birthcity = [string]$reader["birthcity"]
            birthstate = [string]$reader["birthstate"]
        })
    }
    $reader.Close()
    $rows | Export-Csv -Path $OutputPath -NoTypeInformation -Encoding UTF8
    Write-Host "Экспортировано строк: $($rows.Count) в $OutputPath"
} finally {
    $connection.Dispose()
}
