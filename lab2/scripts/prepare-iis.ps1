param([Parameter(Mandatory=$true)][string]$SitePath)
$ErrorActionPreference = 'Stop'
$lab = Split-Path $PSScriptRoot
$src = Join-Path $lab 'wcf-rest'
$site = [IO.Path]::GetFullPath($SitePath)
if ((Test-Path $site) -and (Get-ChildItem -Force $site)) { throw 'Укажите пустую папку для нового IIS-приложения.' }
dotnet build (Join-Path $src 'RosterWcf.csproj') -c Release
if ($LASTEXITCODE -ne 0) { throw 'Ошибка сборки WCF' }
$build = Join-Path $src 'bin/Release/net481'
$bin = New-Item -Force -ItemType Directory -Path (Join-Path $site 'bin')
Copy-Item "$build/*.dll" $bin.FullName
Copy-Item (Join-Path $src 'RosterService.svc') $site
$config = [xml](Get-Content -Raw (Join-Path $src 'Web.config'))
$redirects = Join-Path $build 'RosterWcf.dll.config'
if (Test-Path $redirects) {
    $runtime = ([xml](Get-Content -Raw $redirects)).configuration.runtime
    if ($runtime) { [void]$config.DocumentElement.AppendChild($config.ImportNode($runtime, $true)) }
}
$config.Save((Join-Path $site 'Web.config'))
$ui = Join-Path $lab 'client/wwwroot'
Copy-Item "$ui/*.js","$ui/*.css" $site
$page = [IO.File]::ReadAllText((Join-Path $ui 'index.html')).Replace('data-api="api"', 'data-api="RosterService.svc"')
[IO.File]::WriteAllText((Join-Path $site 'index.html'), $page)
Write-Host "Файлы готовы для IIS: $site"
