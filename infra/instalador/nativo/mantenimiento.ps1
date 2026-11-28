param(
    [ValidateSet('instalar','retirar')][string]$Accion,
    [string]$Programa, [string]$Inventario, [string]$Paquete, [long]$Bytes,
    [int]$Escritorio
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
# Windows PowerShell interpreta un guion aislado como nombre de parámetro con -File.
if ($Programa -eq 'ninguno') { $Programa = '-' }
if ($Inventario -eq 'ninguno') { $Inventario = '-' }
$producto = 'YG-Soluciones\LaMontanaDemo'
$datos = Join-Path $env:LOCALAPPDATA "$producto\nativa"
$registro = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaDemoNativa'
$nodo = Join-Path $PSScriptRoot 'node.exe'
$compartido = Join-Path $env:ProgramData $producto
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$presencia = Join-Path $compartido "nativa-$sid.instalada"

function Componentes([string]$operacion) {
    $salida = & $nodo (Join-Path $PSScriptRoot 'archivos.mjs') $operacion $Programa $Inventario $Paquete $Bytes
    if ($LASTEXITCODE -ne 0) { throw ($salida -join [Environment]::NewLine) }
}
function QuitarCarpetaVacia($ruta) {
    if ([IO.Directory]::Exists($ruta) -and ![IO.Directory]::GetFileSystemEntries($ruta).Length) {
        [IO.Directory]::Delete($ruta)
    }
}
function DirectorioSeguro($ruta) {
    for ($dir = [IO.DirectoryInfo]::new($ruta); $dir; $dir = $dir.Parent) {
        if ($dir.Exists -and ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "La ruta contiene una unión de directorio: $($dir.FullName)"
        }
    }
}
function ArchivoSeguro($ruta) {
    if (Test-Path -LiteralPath $ruta) {
        $item = Get-Item -LiteralPath $ruta -Force
        if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Revisá el archivo inesperado: $ruta"
        }
    }
}
# La ficha pública sólo identifica al usuario de Windows. Permite comprobar la
# instalación aun cuando su perfil privado y su registro estén desconectados.
function FichaCompartida($ruta,$identidad) {
    if (!(Test-Path -LiteralPath $ruta -ErrorAction Stop)) { return $false }
    ArchivoSeguro $ruta
    $info = Get-Item -LiteralPath $ruta -Force
    return $info.Length -le 160 -and [IO.File]::ReadAllText($ruta) -ceq "LaMontanaDemoNativa $identidad"
}
function RegistrarPresencia {
    [void][IO.Directory]::CreateDirectory($compartido)
    if (FichaCompartida $presencia $sid) { return }
    $archivo = [IO.File]::Open($presencia,'CreateNew','Write','Read')
    try {
        $texto = [Text.Encoding]::ASCII.GetBytes("LaMontanaDemoNativa $sid")
        $archivo.Write($texto,0,$texto.Length)
    } finally { $archivo.Dispose() }
}
function OtraDemo {
    $sinAcceso = $null
    # Las ediciones WSL usan la misma vigencia aun cuando su asistente está cerrado.
    foreach ($perfil in (Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\ProfileList\*')) {
        if ($perfil.PSChildName -notmatch '^S-1-(5-21|12-1)-') { continue }
        $propio = $perfil.PSChildName -eq $sid
        $local = if ($propio) { $env:LOCALAPPDATA } else { Join-Path $perfil.ProfileImagePath 'AppData\Local' }
        $raiz = Join-Path $local $producto
        $candidatos = @("$raiz\asistente.properties","$raiz\WSL")
        if (!$propio) {
            try {
                $ficha = Join-Path $compartido "nativa-$($perfil.PSChildName).instalada"
                if (FichaCompartida $ficha $perfil.PSChildName) { return $true }
            } catch { $sinAcceso = $compartido }
            $candidatos += "$raiz\nativa\.yg-demo-programa","$raiz\nativa\postgres.key","$raiz\nativa\sesion.lock"
            $candidatos += Join-Path $local 'Programs\YG Soluciones\LaMontanaDemoNativa\app\version.txt'
            # Las ediciones anteriores también crean este acceso antes del primer arranque,
            # incluso si la carpeta elegida es personalizada y el perfil está desconectado.
            $candidatos += Join-Path $perfil.ProfileImagePath 'AppData\Roaming\Microsoft\Windows\Start Menu\Programs\YG Soluciones\La Montaña Demo.lnk'
            $candidatos += "Registry::HKEY_USERS\$($perfil.PSChildName)\Software\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaDemoNativa"
        }
        foreach ($p in $candidatos) {
            try { if (Test-Path -LiteralPath $p -ErrorAction Stop) { return $true } }
            catch { $sinAcceso = $local }
        }
    }
    if ($sinAcceso) { throw "Windows no permite comprobar si otra cuenta usa la vigencia. Revisá los permisos de $sinAcceso." }
    return $false
}
function PrepararVigencia {
    $dir = Join-Path $env:ProgramData "$producto\vigencia"
    DirectorioSeguro $dir
    if (!(Test-Path -LiteralPath $dir) -or (OtraDemo)) { return }
    foreach ($f in [IO.Directory]::GetFiles($dir)) {
        $nombre = [IO.Path]::GetFileName($f)
        if ($nombre -in 'vigencia.txt','vigencia.lock' -or $nombre -match '^\.vigencia-\d+\.tmp$') {
            ArchivoSeguro $f
            $f
        }
    }
}
function Unidades {
    $mapa = @{}
    foreach ($linea in (& "$env:SystemRoot\System32\subst.exe")) {
        if ($linea -match '^([A-Z]:)\\: => (.+)$') { $mapa[$matches[1]] = $matches[2] }
    }
    return $mapa
}
function CerrarDemo {
    if ($Programa -eq '-') {
        $pidPg = Join-Path $datos 'postgres\postmaster.pid'
        if (Test-Path -LiteralPath $pidPg) {
            $numero = [int](Get-Content -LiteralPath $pidPg -TotalCount 1)
            if ((Get-Process -Id $numero -ErrorAction SilentlyContinue).ProcessName -eq 'postgres') {
                throw 'Hay una base de datos en uso. Cerrá la demo o reiniciá Windows y volvé a intentar.'
            }
        }
        return
    }
    $app = Join-Path $Programa 'app'
    $rutas = @("$app\")
    $mapa = Unidades
    foreach ($unidad in $mapa.Keys) {
        if ($mapa[$unidad] -eq $app) { $rutas += "$unidad\" }
    }
    $fin = (Get-Date).AddSeconds(90)
    do {
        $activos = @(Get-Process -Name javaw,java,node,postgres,pg_ctl,clamd,mailpit,freshclam,sigtool -ErrorAction SilentlyContinue |
            Where-Object { $exe = $_.Path; $exe -and @($rutas | Where-Object { $exe.StartsWith($_,[StringComparison]::OrdinalIgnoreCase) }).Count })
        if (!$activos.Count) { break }
        if ((Get-Date) -ge $fin) { throw 'Cerrá el panel de la demo. Si quedó un servicio en uso, reiniciá Windows y volvé a intentar.' }
        if ((Test-Path -LiteralPath $datos) -and !(Test-Path -LiteralPath "$datos\cerrar")) {
            [IO.File]::Open("$datos\cerrar",'CreateNew','Write','ReadWrite').Dispose()
        }
        Start-Sleep -Milliseconds 400
    } while ($true)
    foreach ($tipo in 'programa','datos') {
        $marca = "$datos\unidad-postgres-$tipo.txt"
        if (!(Test-Path -LiteralPath $marca)) { continue }
        $letra = [IO.File]::ReadAllText($marca).Trim()
        $esperado = if ($tipo -eq 'programa') { $app } else { $datos }
        $mapa = Unidades
        if ($letra -match '^[D-Z]:$' -and $mapa[$letra] -eq $esperado) {
            & "$env:SystemRoot\System32\subst.exe" $letra /D
            if ($LASTEXITCODE) { throw "Windows no pudo retirar la unidad temporal $letra." }
        }
    }
}
function Acceso($carpeta, $crear) {
    $ruta = Join-Path $carpeta 'La Montaña Demo.lnk'
    $destino = Join-Path $Programa 'app\java\bin\javaw.exe'
    $argumentos = '-jar "' + (Join-Path $Programa 'app\panel.jar') + '"'
    $existe = Test-Path -LiteralPath $ruta
    if (!$crear -and !$existe) { return $false }
    DirectorioSeguro $carpeta
    ArchivoSeguro $ruta
    if ($crear) { [void][IO.Directory]::CreateDirectory($carpeta) }
    $link = (New-Object -ComObject WScript.Shell).CreateShortcut($ruta)
    if ($existe -and ($link.TargetPath -ne $destino -or $link.Arguments -ne $argumentos)) { return $false }
    if (!$crear) { [IO.File]::Delete($ruta); return $false }
    $link.TargetPath = $destino
    $link.Arguments = $argumentos
    $link.WorkingDirectory = $Programa
    $link.IconLocation = (Join-Path $Programa 'app\montana.ico') + ',0'
    $link.Save()
    return $true
}

try {
    DirectorioSeguro $compartido
    $propiaRegistrada = FichaCompartida $presencia $sid
    if (!$propiaRegistrada -and (Test-Path -LiteralPath $presencia)) {
        throw "Hay un archivo inesperado en $presencia. Revisalo antes de continuar."
    }
    Componentes 'ubicacion'
    if ($Programa -ne '-' -and $Inventario -ne '-') {
        $ficha = Get-ItemProperty -LiteralPath $registro -ErrorAction SilentlyContinue
        if (!$ficha.UninstallString -and !$ficha.InstallLocation) { Componentes 'reconocer' }
        $desinstalador = Join-Path $Programa 'Desinstalar.exe'
        ArchivoSeguro $desinstalador
        if ([IO.File]::Exists($desinstalador)) {
            $nombre = [Diagnostics.FileVersionInfo]::GetVersionInfo($desinstalador).ProductName
            if ($nombre -and $nombre -ne 'La Montaña Demo') {
                throw "Otro programa usa el nombre Desinstalar.exe en $Programa. Mové ese archivo y reintentá."
            }
        }
    }
    $vigencia = @()
    $dirVigencia = Join-Path $env:ProgramData "$producto\vigencia"
    $ubicacion = "$datos\.yg-demo-programa"
    ArchivoSeguro $ubicacion
    if ($Accion -eq 'retirar') { $vigencia = @(PrepararVigencia) }
    CerrarDemo
    if ($Accion -eq 'instalar') { [void][IO.Directory]::CreateDirectory($datos) }
    $lock = "$datos\sesion.lock"
    if (Test-Path -LiteralPath $datos) {
        $sesion = [IO.File]::Open($lock,'OpenOrCreate','ReadWrite','ReadWrite')
        $sesion.Lock(0,1)
    }
    try {
        Componentes 'validar'
        Componentes $Accion
        if ($Programa -ne '-') {
            $inicio = Join-Path ([Environment]::GetFolderPath('Programs')) 'YG Soluciones'
            $escribir = $Accion -eq 'instalar'
            [void](Acceso $inicio $escribir)
            $conEscritorio = Acceso ([Environment]::GetFolderPath('DesktopDirectory')) ($escribir -and $Escritorio -eq 1)
            if ($escribir) {
                [IO.File]::WriteAllText($ubicacion,($Programa + [Environment]::NewLine + [int]$conEscritorio),[Text.UnicodeEncoding]::new($false,$false))
                RegistrarPresencia
                New-Item -Path $registro -Force | Out-Null
                New-ItemProperty -Path $registro -Name AccesoEscritorio -Value ([int]$conEscritorio) -PropertyType DWord -Force | Out-Null
            } else { QuitarCarpetaVacia $inicio }
        }
        if ($Accion -eq 'retirar') {
            foreach ($f in $vigencia) { [IO.File]::Delete($f) }
            [IO.File]::Delete($ubicacion)
            if ($propiaRegistrada) { [IO.File]::Delete($presencia) }
        }
    } finally { if ($sesion) { $sesion.Dispose() } }
    if ($Accion -eq 'retirar') {
        if (Test-Path -LiteralPath $lock) { [IO.File]::Delete($lock) }
        foreach ($dir in $datos,(Split-Path $datos),(Split-Path (Split-Path $datos))) { QuitarCarpetaVacia $dir }
        foreach ($dir in $dirVigencia,(Split-Path $dirVigencia),(Split-Path (Split-Path $dirVigencia))) { QuitarCarpetaVacia $dir }
    }
} catch {
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'error.txt'), $_.Exception.Message, [Text.UnicodeEncoding]::new($false,$false))
    exit 1
}
