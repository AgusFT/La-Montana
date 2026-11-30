param([string]$Nativo=(Join-Path $PSScriptRoot '..\..\..\nativo'))
$ErrorActionPreference='Stop'
. "$Nativo\mantenimiento.ps1"
. "$Nativo\borrar-perfil.ps1"
$root=Join-Path ([IO.Path]::GetTempPath()) ('lm-borrar-'+[guid]::NewGuid())
$perfil=Join-Path $root 'Perfil con nombre propio'
$otro=Join-Path $root 'Otro perfil'
$null=[IO.Directory]::CreateDirectory($perfil)
$null=[IO.Directory]::CreateDirectory($otro)
try {
    $saved=Join-Path $perfil 'instalacion.json'
    [IO.File]::WriteAllText($saved,'identidad')
    [IO.File]::WriteAllText((Join-Path $otro 'archivo.txt'),'conservar')
    $datos=Join-Path $perfil 'datos'
    $null=[IO.Directory]::CreateDirectory($datos)
    $file=Join-Path $datos 'solo lectura.txt'
    [IO.File]::WriteAllText($file,'eliminar')
    [IO.File]::SetAttributes($file,'ReadOnly')
    # Un enlace en el árbol debe detener el borrado antes de eliminar datos.
    $link=Join-Path $datos 'enlace'
    $null=New-Item -ItemType Junction -Path $link -Target $otro
    try {
        Remove-LmDirectoryContents $perfil $saved
        throw 'Se permitió borrar un árbol con enlaces.'
    } catch {
        if($_.Exception.Message -notmatch 'punto de reanálisis'){throw}
    }
    if(!(Test-Path $file)){throw 'El rechazo eliminó archivos parcialmente.'}
    [IO.Directory]::Delete($link)
    Remove-LmDirectoryContents $perfil $saved
    if(!(Test-Path $saved) -or (Get-ChildItem $perfil -Force).Count -ne 1){throw 'No se conservó solo la identidad para reintentar.'}
    Remove-LmDirectoryContents $perfil $saved
    Remove-LmDirectoryContents $perfil
    [IO.Directory]::Delete($perfil)
    Remove-LmDirectoryContents $perfil
    if([IO.File]::ReadAllText((Join-Path $otro 'archivo.txt')) -ne 'conservar'){throw 'Se modificó otro perfil.'}
    'Borrado de carpeta personalizada, solo lectura, enlaces, reintento y aislamiento verificados.'
} finally {
    if([IO.Directory]::Exists($root)){
        if([IO.Directory]::Exists((Join-Path $perfil 'datos\enlace'))){[IO.Directory]::Delete((Join-Path $perfil 'datos\enlace'))}
        Remove-LmDirectoryContents $root
        [IO.Directory]::Delete($root)
    }
}
