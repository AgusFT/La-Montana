param(
    [ValidateSet('Standard','Desarrollo')][string]$PerfilEntrega,
    [guid]$InstalacionEntrega
)
# El motor carga estas funciones. El Programador de tareas ejecuta únicamente
# la entrega final con el token limitado del usuario del escritorio.
$ErrorActionPreference = 'Stop'

function Get-DesktopOwnerSid {
    if (!('LmDesktopSession' -as [type])) {
        Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class LmDesktopSession {
    [DllImport("user32.dll")] public static extern IntPtr GetShellWindow();
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr window, out uint process);
}
'@
    }
    [uint32]$shellProcessId = 0
    [void][LmDesktopSession]::GetWindowThreadProcessId([LmDesktopSession]::GetShellWindow(),[ref]$shellProcessId)
    $shell = Get-CimInstance Win32_Process -Filter "ProcessId=$shellProcessId"
    if (!$shell -or $shell.SessionId -ne [Diagnostics.Process]::GetCurrentProcess().SessionId) {
        throw 'Abrí el instalador desde el escritorio del usuario que recibirá el comprobante.'
    }
    $owner = Invoke-CimMethod -InputObject $shell -MethodName GetOwnerSid
    if ($owner.ReturnValue -ne 0 -or !$owner.Sid) { throw 'Windows no pudo identificar al usuario del escritorio.' }
    return $owner.Sid
}

function Get-ReceiptFolder($Profile,[guid]$Id) {
    return Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) "LaMontana\Primer acceso\$Profile\$Id"
}

function Write-ReceiptEnvelope($Path,$Values) {
    Add-Type -AssemblyName System.Security
    $bytes = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json $Values -Compress))
    $temp = "$Path.$([guid]::NewGuid()).tmp"
    try {
        $encrypted = [Security.Cryptography.ProtectedData]::Protect($bytes,$null,'LocalMachine')
        [IO.File]::WriteAllBytes($temp,$encrypted)
        [IO.File]::Move($temp,$Path)
    } finally {
        [Array]::Clear($bytes,0,$bytes.Length)
        [IO.File]::Delete($temp)
    }
}

function Read-ReceiptEnvelope($Path) {
    Add-Type -AssemblyName System.Security
    $bytes = [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($Path),$null,'LocalMachine')
    try { return ([Text.Encoding]::UTF8.GetString($bytes) | ConvertFrom-Json) }
    finally { [Array]::Clear($bytes,0,$bytes.Length) }
}

function Get-ConfirmedReceiptEmail($Config,$Receipt) {
    $url = "http://127.0.0.1:$($Config.controlPuerto)"
    $session = [Microsoft.PowerShell.Commands.WebRequestSession]::new()
    $http = @{WebSession=$session;MaximumRedirection=0;UseBasicParsing=$true;TimeoutSec=20}
    # El control sólo escucha en loopback. Windows omite las cookies Secure sobre
    # HTTP incluso aquí. Reenviar únicamente la cookie de sesión a este origen fijo.
    function Sesion-Local {
        $session.Cookies.GetCookies([uri]("https://127.0.0.1:"+$Config.controlPuerto+"/")) | Where-Object { $_.Name -in @('SESSION','JSESSIONID') }
    }
    $csrf = Invoke-RestMethod @http -Uri "$url/api/auth/csrf"
    $headers = @{}; $headers[$csrf.headerName]=$csrf.token
    if ($Config.dominio -or $Config.origenProxy) {
        foreach ($cookie in @(Sesion-Local)) { $cookie.Secure=$false }
    }
    $body = 'username='+[uri]::EscapeDataString($Receipt.correo)+'&password='+[uri]::EscapeDataString($Receipt.contrasena)
    try {
        $null = Invoke-RestMethod @http -Uri "$url/api/auth/login" -Headers $headers -Method Post -ContentType 'application/x-www-form-urlencoded' -Body $body
    } catch {
        if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 401) { return }
        throw
    }
    try {
        if ($Config.dominio -or $Config.origenProxy) { foreach ($cookie in @(Sesion-Local)) { $cookie.Secure=$false } }
        $me = Invoke-RestMethod @http -Uri "$url/api/auth/me"
        if ($me.propietario -and $me.rol -eq 'ADMIN_ADMIN') { return $me.correo }
    } finally {
        $csrf = Invoke-RestMethod @http -Uri "$url/api/auth/csrf"
        $headers[$csrf.headerName]=$csrf.token
        $null = Invoke-RestMethod @http -Uri "$url/api/auth/logout" -Method Post -Headers $headers
    }
}

function Publish-PersonalReceipt($Receipt) {
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
    if ($Receipt.sid -ne $sid.Value -or $Receipt.id -ne $InstalacionEntrega -or $Receipt.perfil -ne $PerfilEntrega) {
        throw 'El comprobante pertenece a otra instalación o cuenta de Windows.'
    }
    $folder = Get-ReceiptFolder $PerfilEntrega $InstalacionEntrega
    $acl = [Security.AccessControl.DirectorySecurity]::new()
    $acl.SetAccessRuleProtection($true,$false)
    $acl.SetOwner($sid)
    foreach ($who in @($sid,[Security.Principal.SecurityIdentifier]::new('S-1-5-18'))) {
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($who,'FullControl','ContainerInherit,ObjectInherit','None','Allow'))
    }
    $null = Resolve-LmPath $folder
    [void][IO.Directory]::CreateDirectory($folder,$acl)
    $personal = Join-Path $folder 'Primer acceso.txt'
    $text = @"
La Montaña | Primer acceso del propietario

Dirección de La Montaña   $($Receipt.url)
Correo registrado         $($Receipt.correo)
Contraseña inicial        $($Receipt.contrasena)

Abrí la dirección de La Montaña, elegí «Ingresar» y usá los datos de arriba.
Podés copiar el correo tal como aparece.

Este archivo es de consulta. Editarlo solo cambia esta copia.
Para cambiar tu contraseña, ingresá a La Montaña y abrí
«Seguridad de la cuenta» → «Cambiar contraseña».

Guardá este archivo en privado. Mientras la contraseña inicial esté vigente,
quien tenga una copia podrá entrar a tu cuenta. Después de cambiarla,
usá tu nueva contraseña. Podés eliminar este archivo cuando quieras.
"@
    $temp = Join-Path $folder ([guid]::NewGuid().ToString()+'.tmp')
    try {
        # La carpeta puede existir después de una interrupción. Revalidar su
        # propietario y excluir permisos heredados antes de escribir el texto.
        $null = Resolve-LmPath $folder
        if ((Get-Acl -LiteralPath $folder).GetOwner([Security.Principal.SecurityIdentifier]) -ne $sid) { throw 'Carpeta personal ajena.' }
        [IO.Directory]::SetAccessControl($folder,$acl)
        if (Get-LmItem $personal) {
            if ([IO.File]::ReadAllText($personal) -cne $text) { throw 'Ya existe otro archivo en el destino del comprobante.' }
        } else {
            [IO.File]::WriteAllText($temp,$text,[Text.UTF8Encoding]::new($true))
            [IO.File]::Move($temp,$personal)
        }
        [IO.File]::SetAttributes($personal,([IO.File]::GetAttributes($personal) -bor [IO.FileAttributes]::ReadOnly))
    } finally { [IO.File]::Delete($temp) }
    return $personal
}

function Confirm-Owner($Config,$Profile,$HomeDir) {
    $dir = Join-Path $HomeDir 'primer-acceso'
    $id = [guid]$Config.id
    $pending = Join-Path $dir "$id.pendiente"
    $ready = Join-Path $dir "$id.entrega"
    while ($true) {
        $state = Local-Api $Config 'estado'
        $complete = $state.cuentasCompletas -and $state.soporteExiste
        if ($complete -and !(Get-LmItem $pending) -and !(Get-LmItem $ready)) { return }
        $sid = Get-DesktopOwnerSid
        if ($complete) {
            if (Get-LmItem $ready) {
                $receipt = Read-ReceiptEnvelope $ready
                [IO.File]::Delete($pending)
                if ($receipt.sid -eq $sid) { return $id.ToString() }
                return
            }
            $receipt = Read-ReceiptEnvelope $pending
            if ($receipt.sid -ne $sid) { return }
            try { $email = Get-ConfirmedReceiptEmail $Config $receipt }
            catch { throw 'La cuenta está creada. Retomá la instalación para verificar y entregar el comprobante pendiente.' }
            if (!$email) {
                [IO.File]::Delete($pending)
                Message 'La cuenta ya existe y sus credenciales actuales son distintas de las del alta pendiente. Usá tus datos vigentes para ingresar.'
                return
            }
            $receipt.correo = $email
            Write-ReceiptEnvelope $ready $receipt
            [IO.File]::Delete($pending)
            return $id.ToString()
        }
        # El resultado del alta se verifica nuevamente al retomar, incluso
        # cuando se perdió la respuesta del backend después de confirmar el alta.
        if (Get-LmItem $ready) { [IO.File]::Delete($ready) }
        if (Get-LmItem $pending) {
            $receipt = Read-ReceiptEnvelope $pending
            if ($receipt.sid -ne $sid) { throw 'Retomá el alta desde el usuario de Windows que la inició.' }
            $owner = @{nombre=$receipt.nombre;apellido=$receipt.apellido;correo=$receipt.correo;contrasena=$receipt.contrasena}
        } else {
            $owner = Read-Owner
            Private-Directory $dir
            $receipt = @{perfil=$Profile;id=$id.ToString();sid=$sid;url=(Get-Entry $Config);nombre=$owner.nombre;apellido=$owner.apellido;correo=$owner.correo;contrasena=$owner.contrasena}
            Write-ReceiptEnvelope $pending $receipt
        }
        try { $null = Local-Api $Config 'cuentas' @{propietario=$owner} }
        catch {
            $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode }
            $state = Local-Api $Config 'estado'
            if (!$state.cuentasCompletas) {
                if ($status -notin 400,409,422) { throw 'No se pudo confirmar el alta. Retomá la instalación desde este usuario de Windows.' }
                [IO.File]::Delete($pending)
                Message 'No se pudo guardar la cuenta. Revisá los datos del propietario. Podés cancelar y retomar con este instalador.'
            }
        } finally { $owner.Clear() }
    }
}

function Send-OwnerReceipt($Profile,[guid]$Id) {
    $state = Get-ProfileState $Profile $Huella
    if (!$state.Complete -or $state.Prior.id -ne $Id) { return 1 }
    $path = Resolve-LmPath (Join-Path $state.Home "primer-acceso\$Id.entrega")
    $lock = [Threading.Mutex]::new($false,"Global\YG-LaMontana-Instalador-$Profile")
    try { $acquired = $lock.WaitOne(0) } catch [Threading.AbandonedMutexException] { $acquired = $true }
    if (!$acquired) { $lock.Dispose(); return 1 }
    try {
        $sid = Get-DesktopOwnerSid
        $receipt = Read-ReceiptEnvelope $path
        if ($receipt.sid -ne $sid -or $receipt.id -ne $Id -or $receipt.perfil -ne $Profile) { return 1 }
        Grant-Path $path ("*"+$sid) 'R' $false $false
        # El programa protegido corre como usuario del escritorio, incluso si
        # otra cuenta autorizó UAC. Nunca escribe elevado en carpetas del usuario.
        $helper = Join-Path $state.Program 'primer-acceso.ps1'
        $action = New-ScheduledTaskAction -Execute "$PSHOME\powershell.exe" -Argument ('-NoLogo -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -WindowStyle Hidden -File "'+$helper+'" -PerfilEntrega '+$Profile+' -InstalacionEntrega '+$Id)
        $principal = New-ScheduledTaskPrincipal -UserId $sid -LogonType Interactive -RunLevel Limited
        $task = 'LaMontana-PrimerAcceso-'+[guid]::NewGuid().ToString()
        $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -ExecutionTimeLimit ([timespan]::FromMinutes(2))
        $null = Register-ScheduledTask -TaskName $task -Principal $principal -Action $action -Settings $settings
        try {
            $scheduler = New-Object -ComObject Schedule.Service
            $scheduler.Connect()
            $registered = $scheduler.GetFolder('\').GetTask($task)
            $null = $registered.RunEx($null,4,[Diagnostics.Process]::GetCurrentProcess().SessionId,$null)
            $limit = [datetime]::UtcNow.AddSeconds(90)
            do {
                Start-Sleep -Milliseconds 250
                $finished = $registered.LastRunTime.Year -gt 2000 -and $registered.GetInstances(0).Count -eq 0
            } while (!$finished -and [datetime]::UtcNow -lt $limit)
            $result = $registered.LastTaskResult
            if (!$finished -or $result -notin 0,2) { return 1 }
            [IO.File]::Delete($path)
            return [int]$result
        } finally { Unregister-ScheduledTask -TaskName $task -Confirm:$false }
    } finally { $lock.ReleaseMutex(); $lock.Dispose() }
}

if ($PerfilEntrega) {
    try {
        . "$PSScriptRoot\mantenimiento.ps1"
        $source = Join-Path $env:ProgramData "LaMontana-Comercial\$PerfilEntrega\primer-acceso\$InstalacionEntrega.entrega"
        $receipt = Read-ReceiptEnvelope $source
        $path = Publish-PersonalReceipt $receipt
    } catch { exit 1 }
    try {
        Start-Process -FilePath $receipt.url
        Start-Process -FilePath ([IO.Path]::Combine([Environment]::SystemDirectory,'notepad.exe')) -ArgumentList ('"'+$path+'"')
    }
    catch { exit 2 }
    exit 0
}
