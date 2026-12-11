param([ValidateSet('Standard','Desarrollo')][string]$Perfil,[guid]$Solicitud)
$ErrorActionPreference='Stop'
$claimed=$false; $requestFile=$null; $request=$null; $lock=$null; $locked=$false
try {
    . "$PSScriptRoot\interfaz.ps1"
    . "$PSScriptRoot\mantenimiento.ps1"
    . "$PSScriptRoot\operaciones.ps1"
    . "$PSScriptRoot\gestionar.ps1" -Perfil $Perfil
    $lock=[Threading.Mutex]::new($false,"Global\YG-LaMontana-Instalador-$Perfil")
    try { $locked=$lock.WaitOne(0) } catch [Threading.AbandonedMutexException] { $locked=$true }
    if (!$locked) { throw 'Ya hay una operación abierta para este perfil. Cerrala antes de continuar.' }
    $state=Get-ProfileState $Perfil ''
    if (!$state.Complete -or $state.Program -ine $PSScriptRoot) { throw 'Abrí el acceso de la instalación correspondiente.' }
    $program=$state.Program; $data=Join-Path $state.Home 'datos'
    $cfg=Read-Properties (Join-Path $data 'instalacion.properties')
    if ($cfg.id -ne $state.Prior.id) { throw 'La identidad del perfil no coincide.' }
    $id=$Solicitud.ToString()
    $info=Local-Api $cfg ('local/'+$id)
    if ($info.instalacion -ne $cfg.id) { throw 'La solicitud corresponde a otro servidor.' }
    if ($info.accion -notin @('CONFIGURAR','IMPRESORAS')) { throw 'Operación local no disponible.' }
    $result=Local-Api $cfg ('local/'+$id+'/confirmar') @{}
    $claimed=$true
    $requestFile=Resolve-LmPath (Join-Path $data ('configuracion-local\solicitudes\'+$id+'.json'))
    $request=[IO.File]::ReadAllText($requestFile)|ConvertFrom-Json
    if ($info.accion -eq 'IMPRESORAS') {
        . "$PSScriptRoot\impresion\preparar-windows.ps1"
        Prepare-LocalPrinters
        $message='Preparación finalizada. Volvé a La Montaña, actualizá las impresoras y asociá el equipo con su sucursal.'
    } else {
        if ((Get-LmSha256 (Join-Path $data 'instalacion.properties')) -ine $request.version) { throw 'La configuración cambió. Actualizá la pantalla y volvé a iniciar la operación.' }
        $values=@{}; foreach ($property in $request.valores.PSObject.Properties) { $values[$property.Name]=[string]$property.Value }
        $next=Complete-LmSettings $values $Perfil $cfg
        Show-InstallationProgress 'Aplicando configuración y comprobando los servicios…'
        Apply-LmConfiguration $Perfil $program $data $cfg $next $id
        Register-Menu $Perfil $program (Get-Entry $next) $state.Prior.version $next.controlPuerto
        $message='La configuración se aplicó. Abrí La Montaña en '+(Get-Entry $next)+"`r`nAcceso local de recuperación: "+(Get-LocalEntry $next)
    }
    $request.estado='COMPLETADA';$request.resultado=$message;$request.valores=@{}
    Close-InstallationProgress
    if ($info.accion -eq 'CONFIGURAR' -and (Get-Entry $cfg) -ne (Get-Entry $next)) { Message $message }
} catch [OperationCanceledException] {
    if ($claimed -and $request) { $request.estado='CANCELADA';$request.resultado='Operación cancelada en Windows.';$request.valores=@{} }
} catch {
    $message=$_.Exception.Message
    foreach ($secret in @($cfg.smtpPassword,$values.smtpPassword)) { if ($secret) { $message=$message.Replace($secret,'[privado]') } }
    if ($claimed -and $request) { $request.estado=if ($_.Exception.Data['ConfiguracionRecuperada']) {'RECUPERADA'} else {'ERROR'};$request.resultado=$message;$request.valores=@{} }
    Add-Type -AssemblyName System.Windows.Forms
    [void][Windows.Forms.MessageBox]::Show($message,'La Montaña · Se requiere atención')
} finally {
    if (Get-Command Close-InstallationProgress -ErrorAction SilentlyContinue) { Close-InstallationProgress }
    if ($claimed -and $request) {
        $tmp=$requestFile+'.'+[guid]::NewGuid().ToString()+'.tmp'
        [IO.File]::WriteAllText($tmp,($request|ConvertTo-Json -Depth 5),[Text.UTF8Encoding]::new($false))
        $backup=$tmp+'.bak'
        [IO.File]::Replace($tmp,$requestFile,$backup)
        [IO.File]::Delete($backup)
        $audit=@{fecha=[DateTime]::UtcNow.ToString('o');actor=$request.actor;accion=$request.accion;resultado=$request.estado;id=$request.id}|ConvertTo-Json -Compress
        [IO.File]::AppendAllText((Join-Path $data 'registros\configuracion-local.jsonl'),($audit+[Environment]::NewLine),[Text.UTF8Encoding]::new($false))
        if (!(Test-Path -LiteralPath (Join-Path $data 'configuracion-pendiente.properties'))) {
            $pause=Join-Path $data 'configuracion-pausa'
            if ((Test-Path -LiteralPath $pause) -and [IO.File]::ReadAllText($pause) -eq $id) { [IO.File]::Delete($pause) }
        }
    }
    if ($lock) { if ($locked) { $lock.ReleaseMutex() }; $lock.Dispose() }
}
