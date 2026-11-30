param([ValidateSet('Standard','Desarrollo')][string]$Perfil,
      [ValidateSet('Menu','Desinstalar')][string]$Accion='Menu',
      [string]$Version,[string]$Huella)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\interfaz.ps1"
. "$PSScriptRoot\mantenimiento.ps1"
. "$PSScriptRoot\operaciones.ps1"

function Record-Agreement($Location,$Id,$Version,$Hash,$Person) {
    Private-Directory $Location
    $dst = Join-Path $Location $Hash
    Private-Directory $dst
    if ((Get-LmSha256 "$PSScriptRoot\EULA.txt") -ne $Hash) { throw 'El texto del acuerdo no coincide con el del instalador.' }
    [IO.File]::Copy("$PSScriptRoot\EULA.txt","$dst\acuerdo.txt",$true)
    $header = [regex]::Match([IO.File]::ReadAllText("$dst\acuerdo.txt"),'(?m)^Versión ([0-9]+) ·')
    if (!$header.Success) { throw 'Falta la versión en el texto contractual.' }
    $act = [ordered]@{acuerdo=$header.Groups[1].Value;sha256=$Hash;instalador=$Version;instalacion=$Id;fecha=[DateTimeOffset]::Now.ToString('o');nombre=$Person.nombre;caracter=$Person.caracter}
    $temp = "$dst\constancia-$([guid]::NewGuid()).tmp"
    [IO.File]::WriteAllText($temp,($act|ConvertTo-Json),$utf8)
    [IO.File]::Move($temp,"$dst\constancia.json")
}

function Test-Agreement($Location,$Id,$Hash) {
    if (!$Id -or !$Hash -or $Hash -notmatch '^[a-f0-9]{64}$') { return $false }
    $path = Join-Path $Location $Hash
    if (!(Test-Path -LiteralPath "$path\constancia.json") -or !(Test-Path -LiteralPath "$path\acuerdo.txt")) { return $false }
    $act = [IO.File]::ReadAllText("$path\constancia.json") | ConvertFrom-Json
    return ($act.instalacion -eq $Id -and $act.sha256 -eq $Hash -and $act.nombre -and $act.caracter -and (Get-LmSha256 "$path\acuerdo.txt") -eq $Hash)
}

function Register-Menu($Profile,$Program,$Url,$Version) {
    $label = "La Montaña - $Profile"
    $root = Join-Path ([Environment]::GetFolderPath('CommonPrograms')) $label
    [void][IO.Directory]::CreateDirectory($root)
    $shell = New-Object -ComObject WScript.Shell
    foreach ($dir in @($root,[Environment]::GetFolderPath('CommonDesktopDirectory'))) {
        $shortcut = $shell.CreateShortcut((Join-Path $dir "$label.url"))
        $shortcut.TargetPath = $Url; $shortcut.Save()
    }
    $helper = $shell.CreateShortcut((Join-Path $root 'Mantenimiento.lnk'))
    $helper.TargetPath = "$PSHOME\powershell.exe"
    $helper.Arguments = '-NoProfile -STA -WindowStyle Hidden -File "'+$Program+'\gestionar.ps1" -Perfil '+$Profile
    $helper.IconLocation = "$Program\montana.ico"; $helper.Save()
    $uninstall = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    $null = New-Item $uninstall -Force
    $props = @{DisplayName=$label;DisplayVersion=$Version;DisplayIcon="$Program\montana.ico";Publisher='YG Soluciones';InstallLocation=$Program;
        UninstallString=('"'+$PSHOME+'\powershell.exe" -NoProfile -STA -WindowStyle Hidden -File "'+$Program+'\gestionar.ps1" -Perfil '+$Profile+' -Accion Desinstalar')}
    foreach ($key in $props.Keys) { $null = New-ItemProperty $uninstall -Name $key -Value $props[$key] -Force }
}

function Confirm-Owner($Config) {
    while ($true) {
        $state = Local-Api $Config 'estado'
        if ($state.cuentasCompletas -and $state.soporteExiste) { return }
        $owner = Read-Owner
        try { $null = Local-Api $Config 'cuentas' @{propietario=$owner} }
        catch {
            $state = Local-Api $Config 'estado'
            if ($state.cuentasCompletas -and $state.soporteExiste) { return }
            Message 'No se pudo guardar la cuenta. Revisá los datos del propietario. Podés cancelar y retomar con este instalador.'
        } finally { $owner.Clear() }
    }
}

function Invoke-Assistant {
    $package = [IO.File]::Exists("$PSScriptRoot\contenido.zip")
    $admin = [Security.Principal.WindowsPrincipal]::new([Security.Principal.WindowsIdentity]::GetCurrent())
    if (!$admin.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        if (!$Perfil -or $package) { throw 'Iniciá el instalador con permisos de administración de Windows.' }
        $p = Start-Process "$PSHOME\powershell.exe" -ArgumentList ('-STA -NoProfile -WindowStyle Hidden -File "'+$PSCommandPath+'" -Perfil '+$Perfil+' -Accion '+$Accion) -Verb RunAs -PassThru -Wait
        return $p.ExitCode
    }
    if (!$Perfil) {
        $choice = Show-Page 'Bienvenida' 'Instalación comercial para imprentas. Standard usa correo real y admite un dominio público. Desarrollo incluye un buzón local para pruebas.' @(
          @{Key='perfil';Label='Perfil de instalación';Type='choice';Values=@('Standard','Desarrollo')})
        $Perfil = $choice.perfil
    }
    $name = "LaMontana-$Perfil"
    $lock = [Threading.Mutex]::new($false,"Global\YG-LaMontana-Instalador-$Perfil")
    try { $acquired = $lock.WaitOne(0) } catch [Threading.AbandonedMutexException] { $acquired=$true }
    if (!$acquired) { $lock.Dispose(); throw 'Ya hay un asistente abierto para este perfil.' }
    try {
        $base = Resolve-LmPath (Join-Path $env:ProgramData 'LaMontana-Comercial')
        $homeDir = Resolve-LmPath (Join-Path $base $Perfil)
        $data = Join-Path $homeDir 'datos'
        $saved = Join-Path $homeDir 'instalacion.json'
        $agreement = Join-Path $homeDir 'licencias'
        $store = Join-Path $homeDir 'respaldos'
        $programBase = Resolve-LmPath (Join-Path $env:ProgramFiles 'La Montana Comercial')
        $prior = $null
        foreach ($parent in @($base,$homeDir)) { if ([IO.Directory]::Exists($parent)) { Private-Directory $parent } }
        if ([IO.File]::Exists($saved)) {
            $prior = [IO.File]::ReadAllText($saved)|ConvertFrom-Json
            Assert-LmComponent $prior.carpeta
            $program = Resolve-LmPath (Join-Path $programBase $prior.carpeta)
        }
        if (!$package -and (!$prior -or $PSScriptRoot -ine $program)) { throw 'Abrí el instalador comercial correspondiente a este equipo.' }
        $op = 'Instalar'
        if ($Accion -eq 'Desinstalar') { $op='Desinstalar' }
        elseif ($prior -and (Test-Path -LiteralPath "$program\inventario.sha256")) {
            $actions = @('Respaldar','Restaurar','Configurar red y correo','Comprobar publicación y correo','Desinstalar')
            if ($package) { $actions = @('Retomar, reparar o actualizar') + $actions }
            $op = (Show-Page "Mantenimiento · $Perfil" 'Los datos y las cuentas pertenecen a esta instalación. Para reparar o actualizar, usá el EXE comercial.' @(
              @{Key='op';Label='Operación';Type='choice';Values=$actions})).op
        }
        if ($op -eq 'Desinstalar') {
            $null = Show-Page 'Retirar el programa' "Se detendrá el servicio y se retirarán sus archivos y accesos. Tu base, los acuerdos y los respaldos se conservan en $homeDir." @() 'Desinstalar'
            Stop-OwnedService $name $program $data
            if (Get-Service $name -ErrorAction SilentlyContinue) { Sc-Command @('delete',$name) }
            Remove-Payload $program
            $label="La Montaña - $Perfil"
            $root=Join-Path ([Environment]::GetFolderPath('CommonPrograms')) $label
            foreach ($file in @((Join-Path $root "$label.url"),(Join-Path $root 'Mantenimiento.lnk'),(Join-Path ([Environment]::GetFolderPath('CommonDesktopDirectory')) "$label.url"))) { [IO.File]::Delete($file) }
            if ([IO.Directory]::Exists($root) -and ![IO.Directory]::GetFileSystemEntries($root).Length) { [IO.Directory]::Delete($root) }
            Remove-Item "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Perfil" -ErrorAction SilentlyContinue
            Message "Programa retirado. Los datos de la imprenta siguen en $homeDir."
            return 0
        }
        if ($op -in @('Respaldar','Restaurar')) {
            Private-Directory $store
            if ($op -eq 'Restaurar') {
                $copies = @(Get-ChildItem -LiteralPath $store -Directory | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'inventario.json') } | Sort-Object Name -Descending | ForEach-Object Name)
                if (!$copies.Count) { throw 'Todavía no hay respaldos de esta instalación.' }
                $selected = (Show-Page 'Restaurar la imprenta' 'Elegí la copia que querés recuperar. Se conservará la carpeta actual de datos.' @(
                    @{Key='copy';Label='Respaldo';Type='choice';Values=$copies}) 'Restaurar').copy
                $source = Join-Path $store $selected
                if ((Read-Properties "$source\datos\instalacion.properties").id -ne $prior.id) { throw 'El respaldo corresponde a otra instalación.' }
            }
            Stop-OwnedService $name $program $data
            try {
                if ($op -eq 'Respaldar') {
                    $dest = Join-Path $store ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
                    Backup-Installation $data $dest
                } else { $dest = Restore-Installation $data $source }
            } finally { Wait-LocalService $name $data }
            Message "Operación completada. Carpeta conservada: $dest"
            return 0
        }
        if ($op -eq 'Configurar red y correo') {
            $file = Join-Path $data 'instalacion.properties'
            $previousConfig = Read-Properties $file
            $next = Read-Settings $Perfil $previousConfig
            Stop-OwnedService $name $program $data
            try {
                Write-Properties $file $next
                Wait-LocalService $name $data
            } catch {
                $failure = $_
                Stop-OwnedService $name $program $data
                Write-Properties $file $previousConfig
                Wait-LocalService $name $data
                throw $failure
            }
            $entry = Get-LocalEntry $next
            Register-Menu $Perfil $program $entry $prior.version
            Message "La vidriera local está en $entry. Desde Mantenimiento podés verificar HTTPS y correo."
            return 0
        }
        if ($op -eq 'Comprobar publicación y correo') {
            $cfg=Read-Properties "$data\instalacion.properties"
            if (!$cfg.dominio) { Message 'HTTPS público pendiente. Esta instalación usa la vidriera local.' }
            else {
                $health=Invoke-WebRequest -UseBasicParsing -Uri ("https://"+$cfg.dominio+'/health') -MaximumRedirection 0 -TimeoutSec 15
                if ($health.StatusCode -eq 200) { Message 'HTTPS responde desde este equipo con un certificado válido. La accesibilidad desde una red externa requiere una comprobación desde esa red.' }
            }
            if ($Perfil -eq 'Standard' -and $cfg.smtpHost) {
                $dest=(Show-Page 'Comprobar correo' 'Enviaremos un código por el SMTP configurado.' @(@{Key='correo';Label='Dirección de prueba'})).correo
                $code=(New-Secret).Substring(0,12).ToUpperInvariant()
                $null=Local-Api $cfg 'correo' @{destino=$dest;codigo=$code}
                $answer=(Show-Page 'Confirmar recepción' 'Leé el mensaje recibido e ingresá el código.' @(@{Key='codigo';Label='Código recibido'})).codigo
                if ($answer -ne $code) { throw 'No se pudo confirmar la recepción del mensaje.' }
                Message 'Recepción del correo confirmada.'
            } else { Message $(if ($Perfil -eq 'Desarrollo') { "Buzón local de pruebas: http://127.0.0.1:$($cfg.buzonPuerto)/" } else { 'SMTP pendiente de configurar.' }) }
            return 0
        }
        if (!$package -or $Version -notmatch '^\d+\.\d+\.\d+$' -or $Huella -notmatch '^[a-f0-9]{64}$' -or (Get-LmSha256 "$PSScriptRoot\EULA.txt") -ne $Huella) { throw 'El paquete comercial está incompleto.' }
        if ($prior -and $prior.version -and [version]$Version -lt [version]$prior.version) { throw 'Esta versión es anterior a la de tu instalación.' }
        $person = $null
        if (!(Test-Agreement $agreement $prior.id $Huella)) {
            $last = $null
            if (Test-Path -LiteralPath $agreement) {
                $last = Get-ChildItem -LiteralPath $agreement -Filter acuerdo.txt -File -Recurse | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1
            }
            $person = Read-Agreement $last $PSScriptRoot
        }
        if (!$prior) {
            $cfg=Read-Settings $Perfil
            $program=Resolve-LmPath (Join-Path $programBase $cfg.leaf)
            if (([IO.Directory]::Exists($program) -and [IO.Directory]::GetFileSystemEntries($program).Length) -or (Get-Service $name -ErrorAction SilentlyContinue) -or [IO.Directory]::Exists($homeDir)) { throw 'La carpeta o el servicio ya existen. Elegí un destino propio o revisá la instalación anterior.' }
            Private-Directory $base
            $initial = Join-Path $base ('.alta-' + [Guid]::NewGuid().ToString('N'))
            Private-Directory $initial
            try {
                $prior=[pscustomobject]@{id=$cfg.id;carpeta=$cfg.leaf;version=$null}
                Record-Agreement "$initial\licencias" $prior.id $Version $Huella $person
                if (!(Test-Agreement "$initial\licencias" $cfg.id $Huella)) { throw 'No se pudo verificar el acuerdo aceptado.' }
                $person=$null
                Private-Directory "$initial\datos"
                $cfg.Remove('leaf')
                Write-Properties "$initial\datos\instalacion.properties" $cfg
                [IO.File]::WriteAllText("$initial\instalacion.json",($prior|ConvertTo-Json),$utf8)
                [IO.Directory]::Move($initial,$homeDir)
            } finally { if ([IO.Directory]::Exists($initial)) { [IO.Directory]::Delete($initial,$true) } }
        } else { $cfg=Read-Properties "$data\instalacion.properties" }
        if ($person) { Record-Agreement $agreement $prior.id $Version $Huella $person }
        if (!(Test-Agreement $agreement $cfg.id $Huella)) { throw 'No se pudo verificar la aceptación para esta instalación.' }
        [void][IO.Directory]::CreateDirectory($programBase)
        Show-InstallationProgress 'Preparando la instalación. Si ya existe una base, se hará un respaldo antes de actualizar.'
        $oldService = Get-Service $name -ErrorAction SilentlyContinue
        $wasRunning = $oldService -and $oldService.Status -eq 'Running'
        Stop-OwnedService $name $program $data
        try {
            if ([IO.File]::Exists("$data\postgres\PG_VERSION")) {
                Private-Directory $store
                Backup-Installation $data (Join-Path $store ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff')))
            }
            Install-Payload $program $data "$PSScriptRoot\contenido.zip" "$PSScriptRoot\inventario.sha256" { param($message) Show-InstallationProgress $message }
        } catch {
            if ($wasRunning) { Start-Service $name }
            throw
        }
        Show-InstallationProgress 'Preparando el servicio y los permisos de Windows…'
        Register-LocalService $name $program $data
        Grant-Path $base "NT SERVICE\$name" 'RX' $false $false
        Grant-Path $homeDir "NT SERVICE\$name" 'RX' $false $false
        Grant-Path $program "NT SERVICE\$name" 'RX' $true
        Grant-Path $program '*S-1-5-32-545' 'RX' $true
        Grant-Path $data "NT SERVICE\$name" 'M' $true
        $prior.version=$Version
        $updated = "$saved.$([guid]::NewGuid()).tmp"
        [IO.File]::WriteAllText($updated,($prior|ConvertTo-Json),$utf8)
        [IO.File]::Replace($updated,$saved,"$updated.bak")
        [IO.File]::Delete("$updated.bak")
        Wait-LocalService $name $data
        Close-InstallationProgress
        Confirm-Owner $cfg
        $localUrl = Get-LocalEntry $cfg
        $response = Invoke-WebRequest -UseBasicParsing -Uri $localUrl -TimeoutSec 20 -MaximumRedirection 0
        if ($response.StatusCode -ne 200) { throw 'La vidriera local todavía no responde.' }
        Register-Menu $Perfil $program $localUrl $Version
        $null = Show-Page 'Instalación local completada' "El propietario y la cuenta técnica están preparados. Ingresá desde la vidriera para configurar tu imprenta. Dirección local: $localUrl. Si configuraste un dominio, comprobá la publicación y el correo desde Mantenimiento." @() 'Abrir La Montaña'
        Start-Process $localUrl
        return 0
    } finally { Close-InstallationProgress; $lock.ReleaseMutex(); $lock.Dispose() }
}

try { $rc = Invoke-Assistant; exit [int]$rc }
catch [OperationCanceledException] { exit 2 }
catch { Message $_.Exception.Message 'La Montaña · Se requiere atención'; exit 1 }
