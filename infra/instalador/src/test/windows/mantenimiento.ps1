param([string]$Script = (Join-Path $PSScriptRoot '..\..\..\nativo\mantenimiento.ps1'))
$ErrorActionPreference = 'Stop'
. $Script
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Join-Path $env:LOCALAPPDATA ('LaMontana-Prueba-' + [Guid]::NewGuid().ToString('N'))
$null = [IO.Directory]::CreateDirectory($root)
try {
    $chunkName = '[turbopack]_runtime.js'
    $chunkPath = Join-Path $root $chunkName
    if ($null -ne (Get-LmItem $chunkPath $chunkName)) { throw 'El archivo nuevo con corchetes debe estar ausente.' }
    [IO.File]::WriteAllText($chunkPath, 'prueba')
    if ((Get-LmItem $chunkPath $chunkName).Name -cne $chunkName) { throw 'Se debe reconocer el nombre literal con corchetes.' }

    $program = Join-Path $root 'programa'
    $data = Join-Path $root 'datos'
    $content = Join-Path $root 'contenido'
    $zip = Join-Path $root 'contenido.zip'
    $manifest = Join-Path $root 'archivos.sha256'
    $file1 = 'bin/instalado.txt'
    $file2 = 'bin/archivo con espacio.txt'
    $foreign = 'bin/ajeno.txt'
    $null = [IO.Directory]::CreateDirectory((Join-Path $content 'bin'))
    [IO.File]::WriteAllText((Join-Path $content $file1), 'sano uno')
    [IO.File]::WriteAllText((Join-Path $content $file2), 'sano dos')
    function Write-FixtureArchive([string[]] $Files) {
        if ([IO.File]::Exists($zip)) { [IO.File]::Delete($zip) }
        $archive = [IO.Compression.ZipFile]::Open($zip, 'Create')
        try {
            foreach ($relative in $Files) {
                $null = [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, (Join-Path $content $relative), $relative)
            }
        } finally { $archive.Dispose() }
        $lines = @($Files | ForEach-Object {
            "$((Get-FileHash -LiteralPath (Join-Path $content $_)).Hash)  $_"
        })
        [IO.File]::WriteAllLines($manifest, [string[]] $lines, [Text.UTF8Encoding]::new($false))
    }
    Write-FixtureArchive @($file1, $file2)
    Install-Payload $program $data $zip $manifest
    [IO.File]::WriteAllText((Join-Path $program $file1), 'alterado')
    [IO.File]::Delete((Join-Path $program $file2))
    [IO.File]::WriteAllText((Join-Path $program $foreign), 'conservar')

    Install-Payload $program $data $zip $manifest
    if ([IO.File]::ReadAllText((Join-Path $program $file1)) -ne 'sano uno') { throw 'No se reparó archivo alterado' }
    if ([IO.File]::ReadAllText((Join-Path $program $file2)) -ne 'sano dos') { throw 'No se restauró archivo ausente' }
    if ([IO.File]::ReadAllText((Join-Path $program $foreign)) -ne 'conservar') { throw 'Se alteró un archivo ajeno' }

    [IO.File]::WriteAllText((Join-Path $content $file1), 'cambio no aplicado')
    [IO.File]::WriteAllText((Join-Path $content $foreign), 'colisión')
    Write-FixtureArchive @($file1, $file2, $foreign)
    $blocked = $false
    try { Install-Payload $program $data $zip $manifest } catch {
        if ($_.Exception.Message -notmatch 'ya pertenece') { throw }
        $blocked = $true
    }
    if (-not $blocked) { throw 'Se permitió una colisión con archivo ajeno' }
    if ([IO.File]::ReadAllText((Join-Path $program $file1)) -ne 'sano uno') { throw 'Se aplicó parcialmente un ZIP rechazado' }
    if ([IO.File]::ReadAllText((Join-Path $program $foreign)) -ne 'conservar') { throw 'Se alteró la colisión ajena' }

    # Un archivo en uso debe dejar el inventario para reintentar. Abrir en
    # modo compartido para lectura pero sin permiso de borrado.
    $locked = [IO.File]::Open((Join-Path $program $file2),'Open','Read','Read')
    try {
        $blocked = $false
        try { Remove-Payload $program } catch {
            if ($_.Exception.Message -notmatch 'No se pudo retirar') { throw }
            $blocked = $true
        }
        if (!$blocked -or !(Test-Path -LiteralPath (Join-Path $program 'inventario.sha256'))) { throw 'Se perdió el inventario tras un bloqueo.' }
    } finally { $locked.Dispose() }
    Remove-Payload $program
    Remove-Payload $program
    if ([IO.File]::Exists((Join-Path $program $file1)) -or [IO.File]::Exists((Join-Path $program $file2))) { throw 'Quedaron archivos inventariados' }
    if ([IO.File]::ReadAllText((Join-Path $program $foreign)) -ne 'conservar') { throw 'Se borró un archivo ajeno' }
    'Pasó la reparación con archivo dañado, ausente y ajeno, colisión y desinstalación'
} finally {
    [IO.Directory]::Delete($root, $true)
}
