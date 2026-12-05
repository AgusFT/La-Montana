$ErrorActionPreference = 'Stop'
$utf8 = [Text.UTF8Encoding]::new($false)

function New-Secret {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [BitConverter]::ToString($bytes).Replace('-','').ToLowerInvariant()
}

function Read-Properties($Path) {
    $values = @{}
    foreach ($line in [IO.File]::ReadAllLines($Path)) {
        if ($line -match '^([A-Za-z][A-Za-z0-9]*)=(.*)$') { $values[$Matches[1]] = $Matches[2].Replace('\\','\') }
    }
    return $values
}

function Write-Properties($Path,$Values) {
    $lines = foreach ($k in $Values.Keys) {
        $v = [string]$Values[$k]
        if ($v -match '[\r\n\x00]' -or $v.StartsWith(' ')) { throw "Revisá el valor de $k." }
        "$k=" + $v.Replace('\','\\')
    }
    $file = "$Path.$([guid]::NewGuid().ToString('N')).tmp"
    [IO.File]::WriteAllLines($file,[string[]]$lines,$utf8)
    if ([IO.File]::Exists($Path)) {
        $backup = "$file.bak"
        [IO.File]::Replace($file,$Path,$backup)
        [IO.File]::Delete($backup)
    } else { [IO.File]::Move($file,$Path) }
}

function Private-Directory($Path) {
    $null = Resolve-LmPath $Path
    $admins = [Security.Principal.SecurityIdentifier]::new('S-1-5-32-544')
    if (![IO.Directory]::Exists($Path)) {
        $acl = [Security.AccessControl.DirectorySecurity]::new()
        $acl.SetAccessRuleProtection($true,$false); $acl.SetOwner($admins)
        foreach ($sid in @($admins,[Security.Principal.SecurityIdentifier]::new('S-1-5-18'))) {
            $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid,'FullControl','ContainerInherit,ObjectInherit','None','Allow'))
        }
        [void][IO.Directory]::CreateDirectory($Path,$acl)
    }
    $owner = (Get-Acl -LiteralPath $Path).GetOwner([Security.Principal.SecurityIdentifier]).Value
    if ($owner -notin @('S-1-5-18','S-1-5-32-544')) { throw "La carpeta ya existe y pertenece a otra cuenta: $Path" }
}

# La clave se mantiene fuera de los respaldos. También normalizamos las ACL de perfiles reparados.
function Assert-PaymentKey($Path) {
    $item = Get-LmItem $Path
    if ($item -and ($item.PSIsContainer -or $item.Length -ne 32)) {
        throw 'La clave de pagos está dañada. Recuperá la clave original o movela a un lugar protegido y volvé a reparar para revincular la cuenta.'
    }
}
function Protect-PaymentKey($Directory,$Service) {
    Private-Directory $Directory
    $path = Resolve-LmPath (Join-Path $Directory 'maestra')
    foreach ($item in @((Get-LmItem $Directory),(Get-LmItem $path))) {
        if (!$item) { continue }
        $acl = if ($item.PSIsContainer) { [Security.AccessControl.DirectorySecurity]::new() }
               else { [Security.AccessControl.FileSecurity]::new() }
        $acl.SetAccessRuleProtection($true,$false)
        $admins = [Security.Principal.SecurityIdentifier]::new('S-1-5-32-544')
        $acl.SetOwner($admins)
        $inherit = if ($item.PSIsContainer) { 'ContainerInherit, ObjectInherit' } else { 'None' }
        foreach ($principal in @($admins,[Security.Principal.SecurityIdentifier]::new('S-1-5-18'),[Security.Principal.NTAccount]::new("NT SERVICE\$Service"))) {
            $rights = if ($principal -is [Security.Principal.NTAccount]) { 'ReadAndExecute' } else { 'FullControl' }
            $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($principal,$rights,$inherit,'None','Allow'))
        }
        $item.SetAccessControl($acl)
    }
    if (Get-LmItem $path) {
        Assert-PaymentKey $path
        return
    }
    $tmp = Join-Path $Directory ([guid]::NewGuid().ToString()+'.tmp')
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes = New-Object byte[] 32
    try { $rng.GetBytes($bytes); [IO.File]::WriteAllBytes($tmp,$bytes); [IO.File]::Move($tmp,$path) }
    finally { $rng.Dispose(); [Array]::Clear($bytes,0,$bytes.Length); [IO.File]::Delete($tmp) }
}

function Restore-NewProfileData($Data,$Config) {
    if (Get-LmItem $Data) { throw 'La recuperación en otro equipo requiere un perfil nuevo.' }
    $backup = Resolve-LmPath $Config.respaldo -External
    $null = Restore-Installation $Data $backup
    $original = Read-Properties (Join-Path $Data 'instalacion.properties')
    $id = [guid]::Empty
    if ($original.modo -cne $Config.modo -or ![guid]::TryParseExact($original.id,'D',[ref]$id) -or
        $id -eq [guid]::Empty -or $original.dbPassword -notmatch '\A[^\s\p{Cc}]{32,256}\z') {
        throw 'El respaldo debe corresponder al perfil elegido y conservar su identidad y base de datos.'
    }
    $Config.id = $original.id
    $Config.dbPassword = $original.dbPassword
}

function Grant-Path($Path, [string[]]$Who, $Rights, [bool]$Recurse = $false, [bool]$Inherit = $true) {
    $argList = @($Path,'/grant:r')
    foreach ($principal in $Who) {
        $argList += if ($Inherit) { "${principal}:(OI)(CI)$Rights" } else { "${principal}:$Rights" }
    }
    if ($Recurse) { $argList += '/T' }
    & "$env:SystemRoot\System32\icacls.exe" @argList | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "No se pudo conceder el acceso necesario en $Path." }
}

function Assert-Port($Address,$Port) {
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Parse($Address),[int]$Port)
    try { $listener.ExclusiveAddressUse = $true; $listener.Start() }
    catch { throw "La dirección $Address y el puerto $Port están en uso o no están disponibles. Elegí otra configuración." }
    finally { $listener.Stop() }
}

function Get-Entry($Config) {
    $origin = if ($Config.origenProxy) { $Config.origenProxy } elseif ($Config.dominio) { 'https://' + $Config.dominio }
    if (!$origin) { return Get-LocalEntry $Config }
    if ($origin -notmatch '^https://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$') { throw 'Revisá el origen HTTPS configurado.' }
    return "$origin/"
}
function Register-RestoredMenu($Profile,$Program,$Data,$Version) {
    $restored = Read-Properties (Join-Path $Data 'instalacion.properties')
    Register-Menu $Profile $Program (Get-Entry $restored) $Version
}
function Get-LocalEntry($Config) {
    if ($Config.dominio) { return "http://127.0.0.1:$($Config.puertoInternoWeb)/" }
    return "http://$($Config.bind):$($Config.webPuerto)/"
}

function Read-Settings($Profile,$Current=$null) {
    $dev = $Profile -eq 'Desarrollo'
    $fields = @(@{Key='leaf';Label='Nombre de la carpeta en Archivos de programa de La Montaña';Value=("Imprenta " + $Profile)},
        @{Key='bind';Label='Dirección IPv4 de la vidriera';Value='127.0.0.1'},
        @{Key='webPuerto';Label='Primer puerto TCP (se reservan siete consecutivos)';Value=$(if ($dev) {'18420'} else {'18320'})})
    if (!$dev) {
        $fields += @(@{Key='dominio';Label='Dominio HTTPS atendido por Caddy (opcional)'},
            @{Key='smtpHost';Label='Servidor SMTP (opcional)'},@{Key='smtpPuerto';Label='Puerto SMTP';Value='587'},
            @{Key='seguridad';Label='Seguridad del correo';Type='choice';Values=@('STARTTLS','TLS','Sin cifrado')},
            @{Key='smtpFrom';Label='Dirección de correo del remitente'},@{Key='smtpUser';Label='Usuario SMTP'},@{Key='smtpPassword';Label='Contraseña SMTP';Type='password'})
    }
    $fields += @{Key='origenProxy';Label='URL pública HTTPS del proxy externo o Funnel (opcional)'}
    if (!$Current) {
        $fields += @{Key='respaldo';Label='Recuperar un respaldo en este perfil nuevo (carpeta local, opcional)'}
    }
    if ($Current) {
        $fields = @($fields | Where-Object { $_.Key -ne 'leaf' })
        foreach ($field in $fields) {
            if ($field.Key -eq 'smtpPassword') { $field.Label='Contraseña SMTP (vacía conserva la actual si se mantiene el usuario)' }
            elseif ($field.Key -eq 'seguridad') {
                $first = if ($Current.smtpSsl -eq 'true') { 'TLS' } elseif ($Current.smtpTls -eq 'true') { 'STARTTLS' } else { 'Sin cifrado' }
                $field.Values = @($first) + @($field.Values | Where-Object { $_ -ne $first })
            } else { $field.Value = $Current[$field.Key] }
        }
    }
    $description = 'Para usar la vidriera en este equipo, conservá 127.0.0.1. Para abrirla desde la red de la imprenta, ingresá la dirección IPv4 de este equipo en esa red.'
    if ($dev) { $description += ' Desarrollo guarda los mensajes en su buzón local de pruebas.' }
    else { $description += ' Para el correo, copiá los datos del proveedor: servidor, puerto, cifrado, remitente y credenciales. Lo habitual es 587 con STARTTLS o 465 con TLS. Podés completarlos después desde Mantenimiento → Configurar red y correo. Con Caddy, dirigí el dominio a los puertos 80 y 443. Con Funnel, usá el campo URL pública y apuntá el túnel a la vidriera local.' }
    $action = if ($Current) { '&Guardar' } else { '&Instalar' }
    while ($true) {
        $v = Show-Page "Configuración · $Profile" $description $fields $action
        foreach ($field in $fields) { $field.Value = $v[$field.Key] }
        try {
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
            if ($v.smtpHost -and !$v.smtpFrom) { throw 'Ingresá el correo remitente autorizado por tu proveedor.' }
            if (!!$v.smtpUser -ne !!$v.smtpPassword -or (($v.smtpUser -or $v.smtpFrom) -and !$v.smtpHost)) { throw 'Completá los datos de conexión del correo.' }
            $base = [int]$v.webPuerto
            if (!$Current -or $v.bind -ne $Current.bind -or $base -ne [int]$Current.webPuerto) { Assert-Port $v.bind $base }
            if (!$Current -or $base -ne [int]$Current.webPuerto) {
                foreach ($offset in 1..6) { Assert-Port '127.0.0.1' ($base+$offset) }
            }
            $v.modo = $Profile.ToUpperInvariant()
            $v.controlPuerto=$base+1; $v.pgPuerto=$base+2; $v.clamPuerto=$base+3
            $v.smtpPruebaPuerto=$base+4; $v.buzonPuerto=$base+5; $v.puertoInternoWeb=$base+6
            $v.smtpTls = ($v.seguridad -eq 'STARTTLS').ToString().ToLowerInvariant()
            $v.smtpSsl = ($v.seguridad -eq 'TLS').ToString().ToLowerInvariant()
            $v.Remove('seguridad')
            if ($Current) {
                foreach ($key in $Current.Keys) { if (!$v.ContainsKey($key)) { $v[$key]=$Current[$key] } }
                return $v
            }
            $v.token=New-Secret; $v.dbPassword=New-Secret; $v.id=[guid]::NewGuid().ToString()
            return $v
        } catch { Message $_.Exception.Message }
    }
}

function Sc-Command([string[]]$Arguments) {
    & "$env:WINDIR\System32\sc.exe" @Arguments | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Windows no pudo completar la operación de servicio $($Arguments[0]) (código $LASTEXITCODE)." }
}

function Register-LocalService($Name,$Program,$Data) {
    $expected = '"'+$Program+'\servicio.exe" '+$Name+' "'+$Program+'" "'+$Data+'"'
    $svc = Get-CimInstance Win32_Service -Filter "Name='$Name'"
    if ($svc) {
        if ($svc.PathName -ine $expected -or $svc.StartName -ine "NT SERVICE\$Name") { throw "Hay otro servicio registrado como $Name. Revisá la instalación." }
    } else {
        $result = Invoke-CimMethod -ClassName Win32_Service -MethodName Create -Arguments @{
            Name=$Name;DisplayName="La Montaña · $Name";PathName=$expected;ServiceType=[byte]16;ErrorControl=[byte]1;
            StartMode='Automatic';DesktopInteract=$false;StartName="NT SERVICE\$Name"
        }
        if ($result.ReturnValue -ne 0) { throw "No se pudo registrar el servicio $Name (código $($result.ReturnValue))." }
    }
    Sc-Command @('sidtype',$Name,'unrestricted')
    Sc-Command @('failure',$Name,'reset=','86400','actions=','restart/60000/restart/120000')
}

function Stop-OwnedService($Name,$Program,$Data) {
    $s = Get-Service -Name $Name -ErrorAction SilentlyContinue
    if ($s) {
        $expected = '"'+$Program+'\servicio.exe" '+$Name+' "'+$Program+'" "'+$Data+'"'
        $svc = Get-CimInstance Win32_Service -Filter "Name='$Name'"
        if ($svc.PathName -ine $expected -or $svc.StartName -ine "NT SERVICE\$Name") { throw "El servicio $Name corresponde a otra instalación." }
        $s.Refresh()
        if ($s.Status -ne 'Stopped') {
            if ($s.Status -ne 'StopPending') { $s.Stop() }
            $s.WaitForStatus('Stopped',[TimeSpan]::FromSeconds(130))
        }
    }
}

function Wait-LocalService($Name,$Data) {
    $stateFile = Join-Path $Data 'estado-runtime.properties'
    if ([IO.File]::Exists($stateFile)) { [IO.File]::Delete($stateFile) }
    Start-Service $Name
    $deadline = [DateTime]::UtcNow.AddMinutes(12)
    while ([DateTime]::UtcNow -lt $deadline) {
        if ([IO.File]::Exists($stateFile)) {
            $state = Read-Properties $stateFile
            if ($state.estado -eq 'SALUDABLE') { return }
            if ($state.estado -eq 'ERROR') { throw "No se pudo iniciar la imprenta. $($state.detalle) Revisá $Data\registros." }
        }
        if ((Get-Service $Name).Status -eq 'Stopped') {
            $svc = Get-CimInstance Win32_Service -Filter "Name='$Name'"
            throw "Windows detuvo $Name (código $($svc.ExitCode)). Revisá $Data\supervisor.log y $Data\registros."
        }
        if ($script:progressForm) { Show-InstallationProgress 'Iniciando la base, el antivirus y la vidriera. El primer inicio puede tardar varios minutos…' }
        Start-Sleep -Seconds 2
    }
    throw "El inicio sigue pendiente. Revisá $Data\registros y retomá la instalación."
}

function Local-Api($Config,$Path,$Body=$null) {
    $url = "http://127.0.0.1:$($Config.controlPuerto)/api/instalador/$Path"
    $headers = @{'X-LaMontana-Instalacion'=$Config.token}
    $client = @{Uri=$url;Headers=$headers;TimeoutSec=30;MaximumRedirection=0;UseBasicParsing=$true}
    if ($null -eq $Body) { return Invoke-RestMethod @client }
    $bytes = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json $Body -Depth 4 -Compress))
    Invoke-RestMethod @client -Method Post -ContentType 'application/json; charset=utf-8' -Body $bytes
}
