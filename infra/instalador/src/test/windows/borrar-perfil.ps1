param([string]$Nativo=(Join-Path $PSScriptRoot '..\..\..\nativo'))
$ErrorActionPreference='Stop'
. "$Nativo\mantenimiento.ps1"
. "$Nativo\borrar-perfil.ps1"
$root=Join-Path ([IO.Path]::GetTempPath()) ('lm-borrar-'+[guid]::NewGuid())
$perfil=Join-Path $root 'Perfil con nombre propio'
$otro=Join-Path $root 'Otro perfil'
$null=[IO.Directory]::CreateDirectory($perfil)
$null=[IO.Directory]::CreateDirectory($otro)
$processOne=$processOther=$null
try {
    # Una ficha antigua debe fijar la ruta real antes de retirar servicio y
    # registro; reintentar no debe cambiar su identidad ni otros campos.
    $identityPath=Join-Path $perfil 'instalacion.json'
    $identity=[pscustomobject]@{id=[guid]::NewGuid().ToString();carpeta='Carpeta anterior';version='0.4.15'}
    [IO.File]::WriteAllText($identityPath,($identity | ConvertTo-Json))
    $state=@{Prior=$identity;Saved=$identityPath;Program=$perfil}
    Save-LmUninstallProgram $state
    Save-LmUninstallProgram $state
    $persisted=[IO.File]::ReadAllText($identityPath) | ConvertFrom-Json
    if($persisted.programa -ne $perfil -or $persisted.id -ne $identity.id -or $persisted.version -ne $identity.version){
        throw 'No se fijó la ruta real conservando la identidad.'
    }

    # Simular exclusivamente el Planificador: comprobar perfil, ejecutable,
    # argumentos y principal antes de deshabilitar o eliminar su tarea.
    $script:taskCalls=[Collections.Generic.List[string]]::new()
    $script:legacyTask=$null
    function Get-ScheduledTask { param($TaskName,$TaskPath) $script:taskCalls.Add("consultar:$TaskName"); $script:legacyTask }
    function Disable-ScheduledTask { param($TaskName,$TaskPath) $script:taskCalls.Add('deshabilitar') }
    function Stop-ScheduledTask { param($TaskName,$TaskPath) $script:taskCalls.Add('detener') }
    function Unregister-ScheduledTask { param($TaskName,$TaskPath,[switch]$Confirm) $script:taskCalls.Add('eliminar'); $script:legacyTask=$null }
    Remove-LmLegacyMailTask 'Desarrollo' $otro
    if($script:taskCalls.Count){throw 'Se consultó la tarea Standard desde Desarrollo.'}
    Remove-LmLegacyMailTask 'Standard' $perfil
    $script:taskCalls.Clear()
    $script:legacyTask=[pscustomobject]@{
        Actions=@([pscustomobject]@{Execute=(Join-Path $otro 'correo\mailpit.exe');Arguments='--smtp 127.0.0.1:1025 --listen 127.0.0.1:8025'})
        Principal=[pscustomobject]@{UserId='SYSTEM'}
    }
    try { Remove-LmLegacyMailTask 'Standard' $perfil; throw 'Se aceptó una tarea ajena.' }
    catch { if($_.Exception.Message -notmatch 'no coincide'){throw} }
    if($script:taskCalls.Count -ne 1){throw 'Se modificó una tarea ajena.'}
    $script:taskCalls.Clear()
    $script:legacyTask.Actions[0].Execute=Join-Path $perfil 'correo\mailpit.exe'
    Remove-LmLegacyMailTask 'Standard' $perfil
    Remove-LmLegacyMailTask 'Standard' $perfil
    if(($script:taskCalls -join ',') -ne 'consultar:LaMontana-Mailpit-Standard,deshabilitar,detener,eliminar,consultar:LaMontana-Mailpit-Standard'){
        throw 'El retiro de la tarea conocida no es reanudable.'
    }

    # Reproducir el menú ya eliminado (incluyendo toda la carpeta padre).
    $menuBase=Join-Path $root 'Menú'
    $desktop=Join-Path $root 'Escritorio'
    $null=[IO.Directory]::CreateDirectory($desktop)
    $access=Get-LmProfileAccessPaths 'Standard' $menuBase $desktop
    Remove-LmProfileAccessFiles $access
    $otherAccess=Get-LmProfileAccessPaths 'Desarrollo' $menuBase $desktop
    $null=[IO.Directory]::CreateDirectory($otherAccess.Menu)
    foreach($shortcut in $otherAccess.Files){[IO.File]::WriteAllText($shortcut,'otro perfil')}
    $null=[IO.Directory]::CreateDirectory($access.Menu)
    [IO.File]::WriteAllText($access.Files[0],'eliminar')
    [IO.File]::WriteAllText($access.Files[2],'eliminar')
    $foreignShortcut=Join-Path $access.Menu 'Ajeno.txt'
    [IO.File]::WriteAllText($foreignShortcut,'conservar')
    Remove-LmProfileAccessFiles $access
    Remove-LmProfileAccessFiles $access
    if((Test-Path -LiteralPath $access.Files[0]) -or (Test-Path -LiteralPath $access.Files[2]) -or !(Test-Path -LiteralPath $foreignShortcut)){
        throw 'No se retiraron solamente los accesos directos propios.'
    }
    [IO.File]::Delete($foreignShortcut)
    Remove-LmProfileAccessFiles $access
    Remove-LmProfileAccessFiles $access
    if((Test-Path -LiteralPath $access.Menu) -or # verificar que los tres accesos del otro perfil sobrevivan
        @($otherAccess.Files | Where-Object { !(Test-Path -LiteralPath $_) }).Count) { throw 'No se aisló el menú del otro perfil.' }

    # Proceso real con el nombre de Mailpit, no requiere instalar servicios ni
    # modificar puertos, registro o tareas del equipo. Ambos usan el loopback.
    foreach($dir in @($perfil,$otro)){
        $null=[IO.Directory]::CreateDirectory((Join-Path $dir 'correo'))
        [IO.File]::Copy((Join-Path ([Environment]::SystemDirectory) 'ping.exe'),(Join-Path $dir 'correo\mailpit.exe'))
    }
    $processOne=Start-Process -FilePath (Join-Path $perfil 'correo\mailpit.exe') -ArgumentList '-t','127.0.0.1' -WindowStyle Hidden -PassThru
    $processOther=Start-Process -FilePath (Join-Path $otro 'correo\mailpit.exe') -ArgumentList '-t','127.0.0.1' -WindowStyle Hidden -PassThru
    Start-Sleep -Milliseconds 500
    if($processOne.HasExited -or $processOther.HasExited){throw 'No se pudo iniciar el proceso de prueba.'}
    Stop-LmRuntimeProcesses $perfil
    if(!$processOne.WaitForExit(5000) -or $processOther.HasExited){throw 'No se aisló el proceso del perfil.'}
    Remove-LmFileIfPresent (Join-Path $perfil 'correo\mailpit.exe')
    Stop-LmRuntimeProcesses $perfil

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
    'Borrado de carpeta personalizada, identidad antigua, tarea heredada, menú ausente, Mailpit bloqueado, solo lectura, enlaces, reintento y aislamiento verificados.'
} finally {
    foreach($process in @($processOne,$processOther)){
        if($process){if(!$process.HasExited){$process.Kill();$null=$process.WaitForExit(5000)};$process.Dispose()}
    }
    if([IO.Directory]::Exists($root)){
        if([IO.Directory]::Exists((Join-Path $perfil 'datos\enlace'))){[IO.Directory]::Delete((Join-Path $perfil 'datos\enlace'))}
        Remove-LmDirectoryContents $root
        [IO.Directory]::Delete($root)
    }
}
