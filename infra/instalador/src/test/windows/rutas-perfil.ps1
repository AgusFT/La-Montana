param([string]$Funciones=(Join-Path $PSScriptRoot '../../../nativo/mantenimiento.ps1'))
$ErrorActionPreference='Stop'
. $Funciones
$base=Join-Path ([IO.Path]::GetTempPath()) ('LaMontana-rutas-'+[guid]::NewGuid())
try {
    $archivos=Join-Path $base 'Program Files'
    $proveedor=Join-Path $archivos 'La Montana Comercial'
    $real=Join-Path $proveedor 'La Montaña'
    $datos=Join-Path $base 'Datos Standard'
    [void][IO.Directory]::CreateDirectory($real)
    [void][IO.Directory]::CreateDirectory($datos)
    $ficha=[pscustomobject]@{carpeta='Imprenta Standard';id=[guid]::NewGuid()}
    $nombre='LaMontana-Standard'
    $servicio=[pscustomobject]@{StartName="NT SERVICE\$nombre";PathName=('"'+$real+'\servicio.exe" '+$nombre+' "'+$real+'" "'+$datos+'\datos"')}
    $encontrada=Resolve-LmProgram $archivos $proveedor $datos $nombre $ficha $real $servicio
    if ($encontrada -cne $real) {throw 'No se respetó la ubicación existente con espacio y eñe.'}
    $otra=Join-Path $proveedor 'Otro taller'
    try { $null=Resolve-LmProgram $archivos $proveedor $datos $nombre $ficha $otra $servicio;throw 'ACEPTADA' }
    catch { if ($_.Exception.Message -notlike '*no coinciden*') { throw } }
    $nueva=Resolve-LmProgram $archivos $proveedor $datos $nombre $ficha $null $null
    if ($nueva -ne (Join-Path $proveedor $ficha.carpeta) -or (Test-Path $nueva)) {throw 'La inspección creó una carpeta antes del alta.'}
    'Rutas de Windows verificadas'
} finally { if ([IO.Directory]::Exists($base)) {[IO.Directory]::Delete($base,$true)} }
