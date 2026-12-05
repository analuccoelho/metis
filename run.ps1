$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$out = Join-Path $PSScriptRoot 'out'
New-Item -ItemType Directory -Force $out | Out-Null
$sources = @(Get-ChildItem 'src/main/java' -Recurse -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 --release 21 -d $out @sources
if ($LASTEXITCODE -ne 0) { throw 'Falha na compilação.' }
Get-ChildItem 'src/main/resources' | Copy-Item -Destination $out -Recurse -Force
& java -cp $out br.com.metis.MetisApplication
