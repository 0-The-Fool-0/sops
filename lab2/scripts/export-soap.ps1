param(
    [string]$ServiceUrl = 'http://localhost/Roster/RosterService.svc',
    [Parameter(Mandatory=$true)][string]$OutputDirectory
)
$ErrorActionPreference = 'Stop'
# Run in Developer PowerShell for Visual Studio (Windows SDK svcutil.exe).
$svcutil = (Get-Command svcutil.exe -ErrorAction Stop).Source
$dir = (New-Item -ItemType Directory -Path $OutputDirectory -Force).FullName
$wsdl = Join-Path $dir 'Roster.wsdl'
Invoke-WebRequest -UseBasicParsing -Uri ("${ServiceUrl}?singleWsdl") -OutFile $wsdl
& $svcutil $wsdl /language:C# /namespace:*,RosterSoapClient "/out:$(Join-Path $dir 'RosterProxy.cs')" "/config:$(Join-Path $dir 'client.config')"
if ($LASTEXITCODE -ne 0) { throw 'svcutil не смог сгенерировать прокси.' }
