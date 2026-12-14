param(
    [string]$JdkBin = "D:\DevTools\IntelliJ IDEA 2026.3.1\jbr\bin"
)

$ErrorActionPreference = "Stop"
$projRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path

if (-not (Test-Path (Join-Path $JdkBin "javac.exe"))) {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) {
        $JdkBin = Join-Path $env:JAVA_HOME "bin"
    } else {
        $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
        if ($cmd) { $JdkBin = Split-Path $cmd.Source -Parent }
        else { throw "未找到 javac.exe，请通过 -JdkBin 指定 Java 25/26 的 bin 目录。" }
    }
}

$javac = Join-Path $JdkBin "javac.exe"
Write-Host "[1/5] 检查 JDK 版本..." -ForegroundColor Cyan
& $javac -version

$outClasses   = Join-Path $projRoot "out\classes"
$outTools     = Join-Path $projRoot "out\tools"
$distDir      = Join-Path $projRoot "dist"
$swingPkgDir  = Join-Path $distDir "医院挂号系统-纯Swing版-组员包"
$swingZipPath = Join-Path $distDir "医院挂号系统-纯Swing版-组员包.zip"

foreach ($d in @($outClasses, $outTools, $swingPkgDir)) {
    if (Test-Path $d) { Remove-Item -Path $d -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $d | Out-Null
}
if (Test-Path $swingZipPath) { Remove-Item -Path $swingZipPath -Force }

Write-Host "[2/5] 编译 src/hospital (UTF-8, Java 25) 并拷贝视觉素材..." -ForegroundColor Cyan
$srcFiles = (Get-ChildItem (Join-Path $projRoot "src\hospital") -Recurse -Filter "*.java").FullName
& $javac -encoding UTF-8 -Xlint:unchecked -cp (Join-Path $projRoot "lib\*") -d $outClasses $srcFiles
if ($LASTEXITCODE -ne 0) { throw "主源码编译失败。" }

$assetsSrc = Join-Path $projRoot "src\hospital\assets"
if (Test-Path $assetsSrc) {
    $assetsDst = Join-Path $outClasses "hospital\assets"
    New-Item -ItemType Directory -Force -Path $assetsDst | Out-Null
    Copy-Item -Path (Join-Path $assetsSrc "*") -Destination $assetsDst -Force
}

Write-Host "[3/5] 编译 tools 验收工具..." -ForegroundColor Cyan
$toolFiles = (Get-ChildItem (Join-Path $projRoot "tools") -Filter "*.java").FullName
if ($toolFiles) {
    & $javac -encoding UTF-8 -cp "$outClasses;$(Join-Path $projRoot 'lib\*')" -d $outTools $toolFiles
    if ($LASTEXITCODE -ne 0) { throw "验收工具编译失败。" }
}

Write-Host "[4/5] 打包纯 Swing 可运行 JAR 与无凭据组员包..." -ForegroundColor Cyan
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$manifestFile = Join-Path $projRoot "out\MANIFEST.MF"
$manifestContent = @(
    "Manifest-Version: 1.0",
    "Main-Class: hospital.App",
    "Class-Path: lib/flatlaf-3.8.jar lib/opengauss-jdbc-5.1.0-og.jar lib/mysql-connector-j-8.4.0.jar",
    ""
) -join "`r`n"
[System.IO.File]::WriteAllText($manifestFile, $manifestContent, [System.Text.UTF8Encoding]::new($false))

$swingJar = Join-Path $distDir "hospital-swing.jar"
if (Test-Path $swingJar) { Remove-Item $swingJar -Force }
$zip = [System.IO.Compression.ZipFile]::Open($swingJar, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $manifestFile, "META-INF/MANIFEST.MF") | Out-Null
    $baseLen = $outClasses.Length + 1
    foreach ($f in (Get-ChildItem -Path $outClasses -Recurse -File)) {
        $entryName = $f.FullName.Substring($baseLen).Replace('\', '/')
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $f.FullName, $entryName) | Out-Null
    }
} finally {
    $zip.Dispose()
}

Copy-Item -Path $swingJar -Destination (Join-Path $swingPkgDir "hospital-swing.jar") -Force
New-Item -ItemType Directory -Force -Path (Join-Path $swingPkgDir "lib"), (Join-Path $swingPkgDir "config"), (Join-Path $swingPkgDir "docs") | Out-Null
Copy-Item -Path (Join-Path $projRoot "lib\*.jar") -Destination (Join-Path $swingPkgDir "lib") -Force
Copy-Item -Path (Join-Path $projRoot "config\*.template") -Destination (Join-Path $swingPkgDir "config") -Force
if (Test-Path (Join-Path $projRoot "docs\使用与演示指南.md")) {
    Copy-Item -Path (Join-Path $projRoot "docs\使用与演示指南.md") -Destination (Join-Path $swingPkgDir "docs\使用与演示指南.md") -Force
}

function Write-LauncherCmd([string]$targetPath, [string]$cfgName, [string]$templateName) {
    $template = @'
@echo off
setlocal EnableExtensions
cd /d "%~dp0"

if not exist "__CFG__" (
    echo [ERROR] Missing config file: __CFG__
    echo Please copy config\__TEMPLATE__ to __CFG__ and fill in your DB host, user, and password.
    pause
    exit /b 1
)

set "JAVA_EXE="
set "JAVAW_EXE="
if exist "D:\DevTools\IntelliJ IDEA 2026.3.1\jbr\bin\javaw.exe" (
    set "JAVA_EXE=D:\DevTools\IntelliJ IDEA 2026.3.1\jbr\bin\java.exe"
    set "JAVAW_EXE=D:\DevTools\IntelliJ IDEA 2026.3.1\jbr\bin\javaw.exe"
) else if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\javaw.exe" (
        set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
        set "JAVAW_EXE=%JAVA_HOME%\bin\javaw.exe"
    )
)
if not defined JAVAW_EXE (
    for /f "delims=" %%p in ('where javaw.exe 2^>nul') do if not defined JAVAW_EXE set "JAVAW_EXE=%%p"
    for /f "delims=" %%p in ('where java.exe 2^>nul') do if not defined JAVA_EXE set "JAVA_EXE=%%p"
)
if not defined JAVAW_EXE (
    echo [ERROR] Java 25+ not found. Please install JDK 25/26 or IntelliJ IDEA JBR 25.
    pause
    exit /b 1
)

set "ADDR="
for /f %%i in ('powershell.exe -NoProfile -Command "(Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.HardwareInterface -and $_.NetAdapter.Status -eq 'Up' } | Select-Object -First 1).IPv4Address.IPAddress"') do set "ADDR=%%i"

start "" "%JAVAW_EXE%" --enable-native-access=ALL-UNNAMED "-Dfile.encoding=UTF-8" "-Dhospital.localAddress=%ADDR%" "-Dhospital.config=__CFG__" -cp "hospital-swing.jar;lib/*" hospital.App
exit /b 0
'@
    [System.IO.File]::WriteAllText($targetPath, $template.Replace('__CFG__', $cfgName).Replace('__TEMPLATE__', $templateName), [System.Text.Encoding]::ASCII)
}

Write-LauncherCmd (Join-Path $swingPkgDir "启动-openGauss.cmd") "db.properties" "db.properties.template"
Write-LauncherCmd (Join-Path $swingPkgDir "启动-MySQL.cmd") "db-mysql.properties" "db-mysql.properties.template"
Compress-Archive -Path (Join-Path $swingPkgDir "*") -DestinationPath $swingZipPath -Force

Write-Host "[5/5] 执行交付包凭据零泄露审计..." -ForegroundColor Cyan
$forbidden = Get-ChildItem -Path $swingPkgDir -Recurse -File | Where-Object {
    $_.Extension -in @(".properties", ".jks", ".p12", ".pem", ".key", ".crt")
}
if ($forbidden) { throw "审计失败！存在敏感文件：$($forbidden.FullName -join ', ')" }
Write-Host "[PASS] 纯 Swing 版构建与无凭据审计全部通过！" -ForegroundColor Green
