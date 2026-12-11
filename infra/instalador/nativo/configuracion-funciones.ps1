# Validación y aplicación compartidas por Mantenimiento y Configuración.
function Get-LmMailMode($Config) {
    if ($Config.modo -eq 'DESARROLLO') { return 'LOCAL' }
    if ($Config.correoModo) { return $Config.correoModo }
    if ($Config.smtpHost) { return 'REAL' }
    return 'NINGUNO'
}
function Assert-LmProfilePorts($Values,$Profile) {
    $other=if ($Profile -eq 'Standard') {'Desarrollo'} else {'Standard'}
    $file=Join-Path ([Environment]::GetFolderPath('CommonApplicationData')) ("LaMontana-Comercial\$other\datos\instalacion.properties")
    if (!(Test-Path -LiteralPath $file)) { return }
    $saved=Read-Properties (Resolve-LmPath $file)
    $keys=@('webPuerto','controlPuerto','pgPuerto','clamPuerto','smtpPruebaPuerto','buzonPuerto','puertoInternoWeb')
    $reserved=@($keys | ForEach-Object { [int]$saved[$_] })
    foreach($key in $keys) { if ([int]$Values[$key] -in $reserved) { throw "El puerto $($Values[$key]) está reservado por el perfil $other, aunque esté detenido. Elegí otro rango." } }
}
function Complete-LmSettings($Values,$Profile,$Current=$null) {
    $v=$Values.Clone(); $dev=$Profile -eq 'Desarrollo'
    $modes=@{'Correo real'='REAL';'Buzón local de pruebas'='LOCAL';'Sin configurar'='NINGUNO'}
    if ($modes.ContainsKey([string]$v.correoModo)) { $v.correoModo=$modes[$v.correoModo] }
    if (!$v.correoModo) { $v.correoModo=if ($dev) {'LOCAL'} elseif ($v.smtpHost) {'REAL'} else {'NINGUNO'} }
    if ($v.correoModo -notin @('REAL','LOCAL','NINGUNO') -or ($dev -and $v.correoModo -ne 'LOCAL')) { throw 'Modo de correo inválido.' }
    if (!$v.smtpPuerto) { $v.smtpPuerto='587' }
    if ($v.seguridad -notin @('TLS','STARTTLS','Sin cifrado')) { throw 'Elegí el cifrado del correo.' }
    if (!$Current) { Assert-LmComponent $v.leaf }
    if (!$Current -and $v.leaf -notmatch '^[\p{L}\p{N}][\p{L}\p{N} _-]{0,38}$') { throw 'Usá hasta 39 letras, números, espacios o guiones para la carpeta.' }
    if ($v.webPuerto -notmatch '^\d{1,5}$' -or [int]$v.webPuerto -lt 1024 -or [int]$v.webPuerto -gt 65529) { throw 'Elegí un puerto entre 1024 y 65529.' }
    $ip = [Net.IPAddress]::Parse($v.bind)
    if ($ip.AddressFamily -ne 'InterNetwork' -or $ip.ToString() -ne $v.bind -or $ip.GetAddressBytes()[0] -in @(0,255) -or $ip.GetAddressBytes()[0] -ge 224) { throw 'Ingresá una dirección IPv4 de este equipo.' }
    $v.origenProxy = ([string]$v.origenProxy).Trim().TrimEnd('/').ToLowerInvariant()
    if ($v.origenProxy -and ($v.dominio -or $v.origenProxy -notmatch '^https://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$')) { throw 'Indicá solo el origen HTTPS del proxy y dejá vacío el dominio de Caddy.' }
    if ($v.dominio -and ($v.dominio -notmatch '^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?$' -or $v.dominio.Length -gt 253)) { throw 'Revisá el nombre de dominio.' }
    if (!$dev -and ($v.smtpPuerto -notmatch '^\d{1,5}$' -or [int]$v.smtpPuerto -notin 1..65535)) { throw 'Puerto SMTP inválido.' }
    if ($Current -and !$v.smtpPassword -and $v.smtpUser -and $v.smtpUser -ceq $Current.smtpUser) { $v.smtpPassword=$Current.smtpPassword }
    if ($v.correoModo -eq 'REAL' -and $v.smtpHost -and !$v.smtpFrom) { throw 'Ingresá el correo remitente autorizado por tu proveedor.' }
    if ($v.correoModo -eq 'REAL' -and (!!$v.smtpUser -ne !!$v.smtpPassword -or (($v.smtpUser -or $v.smtpFrom) -and !$v.smtpHost))) { throw 'Completá los datos de conexión del correo.' }
    $base = [int]$v.webPuerto
    if (!$Current -or $v.bind -ne $Current.bind -or $base -ne [int]$Current.webPuerto) { Assert-Port $v.bind $base }
    if (!$Current -or $base -ne [int]$Current.webPuerto) {
        foreach ($offset in 1..6) { Assert-Port '127.0.0.1' ($base+$offset) }
    }
    if ($v.correoModo -eq 'REAL' -and !$v.smtpHost) { throw 'Completá el servidor de correo real.' }
    if ($v.correoModo -eq 'REAL') {
        if ([Uri]::CheckHostName($v.smtpHost) -eq 'Unknown') { throw 'Revisá el nombre del servidor SMTP.' }
        try { $address=[Net.Mail.MailAddress]::new($v.smtpFrom) } catch { throw 'Revisá la dirección remitente.' }
        if ($address.Address -cne $v.smtpFrom) { throw 'Ingresá solo la dirección del remitente, sin nombre adicional.' }
    }
    if ($v.bind -ne '127.0.0.1' -and !(Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop | Where-Object IPAddress -eq $v.bind)) { throw 'La dirección IPv4 no está asignada a este equipo.' }
    if ($Current -and $base -eq [int]$Current.webPuerto -and $v.correoModo -eq 'LOCAL' -and (Get-LmMailMode $Current) -ne 'LOCAL') { Assert-Port '127.0.0.1' $Current.smtpPruebaPuerto; Assert-Port '127.0.0.1' $Current.buzonPuerto }
    $v.modo = $Profile.ToUpperInvariant()
    $v.controlPuerto=$base+1; $v.pgPuerto=$base+2; $v.clamPuerto=$base+3
    $v.smtpPruebaPuerto=$base+4; $v.buzonPuerto=$base+5; $v.puertoInternoWeb=$base+6
    if ($Current -and $base -eq [int]$Current.webPuerto) {
        # Conservar los puertos del buzón manual adoptado (1025/8025).
        $v.smtpPruebaPuerto=$Current.smtpPruebaPuerto; $v.buzonPuerto=$Current.buzonPuerto
    }
    Assert-LmProfilePorts $v $Profile
    $v.smtpTls = ($v.seguridad -eq 'STARTTLS').ToString().ToLowerInvariant()
    $v.smtpSsl = ($v.seguridad -eq 'TLS').ToString().ToLowerInvariant()
    $v.Remove('seguridad')
    if ($Current) {
        foreach ($key in $Current.Keys) { if (!$v.ContainsKey($key)) { $v[$key]=$Current[$key] } }
        return $v
    }
    $v.token=New-Secret; $v.dbPassword=New-Secret; $v.id=[guid]::NewGuid().ToString()
    return $v
}

function Assert-LmNoPrintJobs {
    if (@(Get-Printer -ErrorAction Stop | ForEach-Object { Get-PrintJob -PrinterName $_.Name -ErrorAction Stop }).Count) {
        throw 'Esperá a que terminen los trabajos de impresión antes de aplicar cambios.'
    }
}

function Apply-LmConfiguration($Profile,$Program,$Data,$Previous,$Next,[string]$Operation) {
    Invoke-LmMaintenance {
        Assert-LmNoPrintJobs
        $service='LaMontana-'+$Profile
        $file=Join-Path $Data 'instalacion.properties'
        $backup=Join-Path $Data 'configuracion-anterior.properties'
        $journal=Join-Path $Data 'configuracion-pendiente.properties'
        if (Test-Path -LiteralPath $journal) { throw 'Hay una configuración pendiente de recuperación. Usá Iniciar o recuperar La Montaña.' }
        if ((Get-Service $service -ErrorAction Stop).Status -eq 'Running') {
            $null=Local-Api $Previous 'local/pausa' @{id=$Operation}
        }
        if (Test-Path -LiteralPath $backup) {
            if ((Get-LmSha256 $backup) -ne (Get-LmSha256 $file)) { throw 'Hay una copia anterior pendiente de revisión. Abrí Mantenimiento.' }
            [IO.File]::Delete($backup)
        }
        try {
            [IO.File]::Copy($file,$backup,$false)
            Write-Properties $journal @{id=$Operation;fase='RECUPERANDO'}
            Stop-OwnedService $service $Program $Data
            Write-Properties $file $Next
            Write-Properties $journal @{id=$Operation;fase='PREPARADA'}
            Wait-LocalService $service $Data
        } catch {
            $failure=$_
            Stop-OwnedService $service $Program $Data
            if (!(Test-Path -LiteralPath $backup)) { throw 'La operación se interrumpió. Consultá el estado y los registros antes de reintentar.' }
            [IO.File]::Copy($backup,$file,$true)
            Write-Properties $journal @{id=$Operation;fase='RECUPERANDO'}
            Wait-LocalService $service $Data
            $recovered=[InvalidOperationException]::new(('Se recuperó la configuración anterior. '+$failure.Exception.Message),$failure.Exception)
            $recovered.Data['ConfiguracionRecuperada']=$true
            throw $recovered
        }
    }
}

# Compatibilidad con el arreglo manual de correo Standard. Solo se adopta la tarea exacta del perfil.
function Prepare-LmLegacyMail($Profile,$Program,$Data,$Config) {
    if ($Profile -ne 'Standard') { return }
    $name='LaMontana-Mailpit-Standard'
    $task=Get-ScheduledTask -TaskName $name -TaskPath '\' -ErrorAction SilentlyContinue
    if (!$task) { return }
    $exe=Resolve-LmPath (Join-Path $Program 'correo\mailpit.exe')
    if (@($task.Actions).Count -ne 1 -or $task.Actions[0].Execute -ine $exe -or
        $task.Actions[0].Arguments -cne '--smtp 127.0.0.1:1025 --listen 127.0.0.1:8025' -or
        $task.Principal.UserId -notin @('SYSTEM','S-1-5-18') -or $Config.smtpHost -ne '127.0.0.1' -or $Config.smtpPuerto -ne '1025') {
        throw 'La tarea de correo local no coincide con el arreglo conocido. Se conservó sin cambios; revisala antes de actualizar.'
    }
    $connections=@(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -in @(1025,8025) })
    foreach ($connection in $connections) {
        if ($connection.LocalAddress -ne '127.0.0.1' -or (Get-Process -Id $connection.OwningProcess -ErrorAction Stop).Path -ine $exe) {
            throw 'Un puerto del correo pertenece a otro proceso o no está limitado a esta PC. Se conservó sin cambios.'
        }
    }
    if ($connections.Count -ne 0 -and ($connections.Count -ne 2 -or @($connections.OwningProcess|Sort-Object -Unique).Count -ne 1)) { throw 'El buzón local está incompleto. Revisalo antes de actualizar.' }
    $null=Show-Page 'Conservar el buzón local de pruebas' 'Encontramos el correo preparado con el script manual. Guardaremos sus mensajes y La Montaña administrará el buzón desde ahora. La tarea antigua se retirará después de comprobar el nuevo servicio.' @() 'Conservar y continuar'
    $archive=Join-Path $Data ('correo-anterior-'+[DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
    Private-Directory $archive
    $messages=Join-Path $archive 'mensajes';[void][IO.Directory]::CreateDirectory($messages)
    [IO.File]::WriteAllText((Join-Path $archive 'tarea.xml'),(Export-ScheduledTask -TaskName $name -TaskPath '\'),[Text.Encoding]::Unicode)
    Write-Properties (Join-Path $archive 'instalacion.properties') $Config
    $total=0
    if ($connections.Count) {
        $total=(Invoke-RestMethod -UseBasicParsing -Uri 'http://127.0.0.1:8025/api/v1/messages?limit=1' -TimeoutSec 15).total
        & $exe dump --http http://127.0.0.1:8025 --max-message-size 1024 $messages 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0 -or @(Get-ChildItem -LiteralPath $messages -Filter '*.eml').Count -ne $total) { throw 'No se pudo conservar todo el buzón. La tarea original sigue intacta.' }
    }
    $legacy=@{Name=$name;Archive=$archive;Count=$total;Original=$Config.Clone();Data=$Data;Program=$Program}
    try {
        Disable-ScheduledTask -TaskName $name -TaskPath '\' | Out-Null
        Stop-ScheduledTask -TaskName $name -TaskPath '\'
        $limit=[DateTime]::UtcNow.AddSeconds(20)
        while (Get-NetTCPConnection -State Listen -LocalPort 1025,8025 -ErrorAction SilentlyContinue) {
            if ([DateTime]::UtcNow -gt $limit) { throw 'El buzón anterior no se detuvo. No se reemplazó.' }
            Start-Sleep -Milliseconds 250
        }
        $Config.correoModo='LOCAL';$Config.smtpPruebaPuerto='1025';$Config.buzonPuerto='8025'
        Write-Properties (Join-Path $Data 'instalacion.properties') $Config
        return $legacy
    } catch { Restore-LmLegacyMail $legacy; throw }
}
function Restore-LmLegacyMail($Legacy) {
    if (!$Legacy) { return }
    Write-Properties (Join-Path $Legacy.Data 'instalacion.properties') $Legacy.Original
    Enable-ScheduledTask -TaskName $Legacy.Name -TaskPath '\' | Out-Null
    Start-ScheduledTask -TaskName $Legacy.Name -TaskPath '\'
    $limit=[DateTime]::UtcNow.AddSeconds(20)
    while (!(Get-NetTCPConnection -State Listen -LocalPort 1025 -ErrorAction SilentlyContinue)) {
        if ([DateTime]::UtcNow -gt $limit) { throw 'El correo anterior requiere atención. Sus mensajes exportados se conservaron.' }
        Start-Sleep -Milliseconds 250
    }
    if ($Legacy.Count -gt 0) {
        & (Join-Path $Legacy.Program 'correo\mailpit.exe') ingest --smtp-addr 127.0.0.1:1025 (Join-Path $Legacy.Archive 'mensajes') 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Los mensajes anteriores quedaron conservados para recuperación en la carpeta correo-anterior de los datos.' }
    }
}
function Complete-LmLegacyMail($Legacy) {
    if (!$Legacy) { return }
    $cfg=Read-Properties (Join-Path $Legacy.Data 'instalacion.properties')
    if ($cfg.correoModo -ne 'LOCAL') { throw 'La migración del buzón requiere revisión. Los mensajes exportados se conservaron.' }
    if ($Legacy.Count -gt 0) {
        & (Join-Path $Legacy.Program 'correo\mailpit.exe') ingest --smtp-addr ("127.0.0.1:"+$cfg.smtpPruebaPuerto) (Join-Path $Legacy.Archive 'mensajes') 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'El buzón está disponible, pero hay mensajes exportados pendientes de importar. Se conservó el respaldo.' }
        $count=(Invoke-RestMethod -UseBasicParsing -Uri ("http://127.0.0.1:"+$cfg.buzonPuerto+'/api/v1/messages?limit=1') -TimeoutSec 15).total
        if ($count -lt $Legacy.Count) { throw 'No se confirmó la importación de todos los mensajes. Se conservó el respaldo.' }
    }
    Unregister-ScheduledTask -TaskName $Legacy.Name -TaskPath '\' -Confirm:$false
    Write-Properties (Join-Path $Legacy.Archive 'resultado.properties') @{estado='INCORPORADO';mensajes=$Legacy.Count}
}
