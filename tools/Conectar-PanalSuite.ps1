param([string]$Serial)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (!$env:JAVA_HOME) { $env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr" }
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { throw "No se encontro adb en $adb. Configura ANDROID_HOME." }

function Test-ServicePort([int]$port) {
    $client = New-Object Net.Sockets.TcpClient
    try { $client.Connect('127.0.0.1', $port); return $true }
    catch [Net.Sockets.SocketException] { return $false }
    finally { $client.Dispose() }
}

function Start-PanalService([string]$name, [int]$port) {
    if (Test-ServicePort $port) { return }
    $dir = Join-Path $root "services\$name"
    $log = Join-Path $env:TEMP "panalsuite-$name"
    $process = Start-Process -FilePath (Join-Path $dir 'mvnw.cmd') -ArgumentList 'spring-boot:run' -WorkingDirectory $dir -WindowStyle Hidden -PassThru -RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err"
    Write-Host "Iniciando $name en el puerto $port..."
    $limit = (Get-Date).AddMinutes(4)
    while (!(Test-ServicePort $port)) {
        if ($process.HasExited -or (Get-Date) -gt $limit) { throw "Revisa $log.log y $log.err." }
        Start-Sleep -Seconds 1
    }
}

Start-PanalService tickets 8080
Start-PanalService comments 8081
$target = @()
if ($Serial) { $target = @('-s', $Serial) }
Write-Host 'Conecta el telefono y acepta la depuracion USB. Si hay varios dispositivos, indica -Serial.'
& $adb @target wait-for-device
if ($LASTEXITCODE) { throw 'No se pudo seleccionar el dispositivo. Consulta adb devices.' }
foreach ($port in 8080, 8081) {
    & $adb @target reverse "tcp:$port" "tcp:$port"
    if ($LASTEXITCODE) { throw "No se pudo enlazar el puerto $port." }
}
Write-Host 'Conexion preparada. Abre PanalSuite y pulsa Actualizar solicitudes.'
