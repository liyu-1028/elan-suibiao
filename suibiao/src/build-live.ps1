param([string]$Jdk=$env:JAVA_HOME)
$ErrorActionPreference="Stop"
Set-Location -LiteralPath $PSScriptRoot
$net=Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
if (!$Jdk) { $Jdk=Split-Path (Split-Path (Get-Command javac.exe).Source) }
$tempDir=Join-Path $env:TEMP ("suibiao-build-"+[guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tempDir | Out-Null
& "$Jdk\bin\javac.exe" -encoding UTF-8 --release 17 -d $tempDir SuiBiaoLive.java
if($LASTEXITCODE){throw "Requires JDK 17 or later"}
& "$Jdk\bin\jar.exe" cf ..\SuiBiaoPanel.jar -C $tempDir . defaults.xml
if($LASTEXITCODE){throw "jar packaging failed"}
& "$net\csc.exe" /nologo /codepage:65001 /target:winexe /platform:x64 /optimize+ /out:..\SuiBiaoLive.exe /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Xml.Linq.dll /resource:defaults.xml,defaults.xml /resource:types.xml,types.xml /resource:prefs.xml,prefs.xml LiveLauncher.cs ElanPaths.cs
if($LASTEXITCODE){throw "Launcher compilation failed"}
