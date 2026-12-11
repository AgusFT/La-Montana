param([string]$Native=(Join-Path $PSScriptRoot '../../../nativo'))
$ErrorActionPreference='Stop'
. (Join-Path $Native 'mantenimiento.ps1')
. (Join-Path $Native 'operaciones.ps1')
$base=Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) ('Temp\LaMontana-configuracion-'+[guid]::NewGuid())
[void][IO.Directory]::CreateDirectory($base)
try {
    $current=@{id='prueba';modo='STANDARD';bind='127.0.0.1';webPuerto='18080';smtpPruebaPuerto='1025';buzonPuerto='8025';correoModo='REAL';smtpHost='smtp.example.test';smtpPuerto='587';smtpUser='usuario';smtpPassword='secreto';smtpFrom='correo@example.test';token=('t'*32);dbPassword=('p'*32)}
    $values=$current.Clone();$values.seguridad='STARTTLS';$values.smtpPassword=''
    $same=Complete-LmSettings $values Standard $current
    if ($same.smtpPassword -ne 'secreto' -or $same.smtpPruebaPuerto -ne '1025' -or $same.id -ne 'prueba') { throw 'Se perdieron datos al editar.' }
    $values.correoModo='LOCAL';$managed=$current.Clone();$managed.correoModo='LOCAL';$local=Complete-LmSettings $values Standard $managed
    if ($local.correoModo -ne 'LOCAL' -or $local.smtpPassword -ne 'secreto') { throw 'Se perdió el correo real al elegir el buzón.' }
    foreach ($bad in @(@{correoModo='OTRO'},@{bind='8.8.8.8'},@{smtpPuerto='70000'},@{dominio='imprenta.test';origenProxy='https://otra.test'},@{smtpHost='smtp host'},@{smtpFrom='incorrecto'})) {
        $v=$values.Clone();$v.correoModo='REAL';foreach($k in $bad.Keys){$v[$k]=$bad[$k]}
        $rejected=$false;try{$null=Complete-LmSettings $v Standard $current}catch{$rejected=$true}
        if (!$rejected) { throw 'Se aceptó un valor inválido.' }
    }
    $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);$listener.Start()
    try { $blocked=$false;try{Assert-Port '127.0.0.1' $listener.LocalEndpoint.Port}catch{$blocked=$true};if(!$blocked){throw 'Puerto ocupado aceptado'} } finally {$listener.Stop()}
    Write-Properties (Join-Path $base 'instalacion.properties') $local
    if ((Read-Properties (Join-Path $base 'instalacion.properties')).smtpPassword -ne 'secreto') { throw 'Fallo al guardar.' }
    foreach($file in Get-ChildItem -LiteralPath $Native -Filter '*.ps1' -Recurse){
        $tokens=$null;$errors=$null;[void][Management.Automation.Language.Parser]::ParseFile($file.FullName,[ref]$tokens,[ref]$errors)
        if($errors.Count){throw ('Sintaxis PowerShell inválida: '+$file.Name+' '+($errors.Message -join '; '))}
    }
    $original=Join-Path $base 'datos';$copy=Join-Path $base 'respaldo';$restored=Join-Path $base 'restaurado'
    [void][IO.Directory]::CreateDirectory((Join-Path $original 'postgres\global'))
    [void][IO.Directory]::CreateDirectory((Join-Path $original 'configuracion-local\autorizaciones'))
    [IO.File]::WriteAllText((Join-Path $original 'postgres\PG_VERSION'),'18')
    [IO.File]::WriteAllText((Join-Path $original 'postgres\global\pg_control'),'fixture de archivos, no base ejecutable')
    [IO.File]::WriteAllText((Join-Path $original 'configuracion-local\autorizaciones\sesion.json'),'permiso temporal')
    Write-Properties (Join-Path $original 'instalacion.properties') $current
    Backup-Installation $original $copy
    $null=Restore-Installation $restored $copy
    if ((Test-Path (Join-Path $restored 'configuracion-local')) -or !(Test-Path (Join-Path $restored 'impresion-restaurada')) -or !(Test-Path (Join-Path $restored 'pagos-restaurados'))) { throw 'La restauración recuperó autorizaciones temporales o perdió las marcas de recuperación.' }
    if ((Read-Properties (Join-Path $restored 'instalacion.properties')).id -ne $current.id) { throw 'La restauración perdió la identidad.' }
    . (Join-Path $Native 'impresion\preparar-windows.ps1')
    function Add-Printer { throw 'MUTACION_INESPERADA' }
    function Show-Page { param($Title,$Description,$Fields)
        if ($Title -eq 'Preparar impresoras') { return @{op='Agregar impresora IPP de la red local'} }
        return @{nombre='Cola de prueba';direccion=$script:testIpp}
    }
    function Get-Printer { param($Name) if ($Name -and $script:exists) { return @{Name=$Name} }; if (!$Name) { return @{Name='Cola existente'} } }
    function Get-PrintJob { param($PrinterName) if ($script:jobs) { return @{Id=1} } }
    try {
        foreach($case in @(@{url='http://8.8.8.8/ipp/print';exists=$false;jobs=$false;message='red IPv4 privada'},@{url='http://192.168.1.50/ipp/print';exists=$true;jobs=$false;message='ya existe'},@{url='http://192.168.1.50/ipp/print';exists=$false;jobs=$true;message='terminen los trabajos'})) {
            $script:testIpp=$case.url;$script:exists=$case.exists;$script:jobs=$case.jobs
            $rejected=$false;try{Prepare-LocalPrinters}catch{if($_.Exception.Message -notlike ('*'+$case.message+'*')){throw};$rejected=$true}
            if(!$rejected){throw 'Se aceptó un alta de impresora insegura.'}
        }
    } finally { foreach($function in @('Add-Printer','Show-Page','Get-Printer','Get-PrintJob')) { Remove-Item ('Function:'+$function) } }
    Write-Properties (Join-Path $base 'estado-runtime.properties') @{estado='SALUDABLE'}
    function Get-Service { [pscustomobject]@{Status='Running'} }
    function Start-Service { throw 'No se debe iniciar de nuevo un servicio saludable.' }
    try {
        Wait-LocalService 'servicio-simulado' $base
        if (!(Test-Path (Join-Path $base 'estado-runtime.properties'))) { throw 'Se borró el estado de un servicio saludable.' }
    } finally { Remove-Item Function:Get-Service; Remove-Item Function:Start-Service }
    'Configuración: modos, contraseña, puertos, dirección local y sintaxis PowerShell verificados'
    'Respaldo/restauración de archivos: identidad y revocación de permisos temporales verificadas'
    'Impresoras: IP pública, nombre duplicado y trabajos pendientes rechazados sin modificar colas'
} finally { [IO.Directory]::Delete($base,$true) }
