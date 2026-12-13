param([ValidateSet('Standard','Desarrollo')][string]$Perfil,
      [ValidateSet('Menu','Desinstalar')][string]$Accion='Menu',
      [string]$Version,[string]$Huella,
      [switch]$Consultar,[switch]$EntregarComprobante,[long]$Asistente,[int]$Estado,[string]$Aceptado,
      [ValidateSet('Instalar','Reparar','Respaldar','Restaurar','Configurar','Comprobar','Impresoras','Desinstalar','BorrarTodo')][string]$Operacion)
$ErrorActionPreference = 'Stop'

function Get-AgreementVersion($Path) {
    return [regex]::Match([IO.File]::ReadAllText($Path),'(?m)^Versión ([0-9]+) ·').Groups[1].Value
}

function Record-Agreement($Location,$Id,$Version,$Hash) {
    $source = "$PSScriptRoot\EULA.txt"
    if ((Get-LmSha256 $source) -ne $Hash) { throw 'El texto del acuerdo no coincide con el del instalador.' }
    $termsVersion = Get-AgreementVersion $source
    if (!$termsVersion) { throw 'Falta la versión en el texto del acuerdo de licencia.' }
    Private-Directory $Location
    $dst = Join-Path $Location $Hash
    Private-Directory $dst
    Copy-AgreementFile $source "$dst\acuerdo.txt" $Hash
    $act = [ordered]@{aceptado=$true;acuerdo=$termsVersion;sha256=$Hash;instalador=$Version;instalacion=$Id;fecha=[DateTimeOffset]::Now.ToString('o')}
    $temp = "$dst\constancia-$([guid]::NewGuid()).tmp"
    try {
        [IO.File]::WriteAllText($temp,($act|ConvertTo-Json),$utf8)
        Publish-AgreementFile $temp "$dst\constancia.json"
    } finally { [IO.File]::Delete($temp) }
}

function Publish-AgreementFile($Temp,$Path) {
    if (Get-LmItem $Path) {
        [IO.File]::Replace($Temp,$Path,"$Temp.bak")
        [IO.File]::Delete("$Temp.bak")
    } else { [IO.File]::Move($Temp,$Path) }
}

function Copy-AgreementFile($Source,$Path,$Hash) {
    if ((Get-LmItem $Path) -and (Get-LmSha256 $Path) -eq $Hash) { return }
    $temp = "$Path.$([guid]::NewGuid()).tmp"
    try {
        [IO.File]::Copy($Source,$temp)
        if ((Get-LmSha256 $temp) -ne $Hash) { throw 'No se pudo verificar la copia del acuerdo de licencia.' }
        Publish-AgreementFile $temp $Path
    } finally { [IO.File]::Delete($temp) }
}

function Test-Agreement($Location,$Id,$Hash) {
    if (!$Id -or $Hash -notmatch '\A[a-f0-9]{64}\z') { return $false }
    $path = Join-Path $Location $Hash
    try {
        if (!(Get-LmItem $Location) -or !(Get-LmItem $path) -or !(Get-LmItem "$path\constancia.json") -or !(Get-LmItem "$path\acuerdo.txt")) { return $false }
        $json = [IO.File]::ReadAllText("$path\constancia.json").Trim()
        if (!$json.StartsWith('{')) { return $false }
        $act = $json | ConvertFrom-Json
        $termsVersion = Get-AgreementVersion "$path\acuerdo.txt"
        $date = $act.fecha
        if ($date -is [datetime] -or $date -is [DateTimeOffset]) { $date = $date.ToString('o') }
        $parsed = [DateTimeOffset]::MinValue
        if (!$termsVersion -or [string]$act.instalacion -ne $Id -or [string]$act.sha256 -ne $Hash -or [string]$act.acuerdo -ne $termsVersion -or
            [string]$act.instalador -notmatch '\A\d+\.\d+\.\d+\z' -or
            [string]$date -notmatch '\A\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{7}(?:Z|[+-]\d{2}:\d{2})\z' -or
            ![DateTimeOffset]::TryParse([string]$date,[ref]$parsed) -or
            (Get-LmSha256 "$path\acuerdo.txt") -ne $Hash) { return $false }
        if ($act.PSObject.Properties['aceptado']) { return ($act.aceptado -is [bool] -and $act.aceptado) }
        return ($act.nombre -is [string] -and $act.nombre.Trim().Length -in 2..150 -and [string]$act.caracter -cin @('Titular','Representante autorizado'))
    } catch { return $false }
}

function Get-ProfileState($Profile,$Hash) {
    $base = Resolve-LmPath (Join-Path ([Environment]::GetFolderPath('CommonApplicationData')) 'LaMontana-Comercial')
    $homeDir = Resolve-LmPath (Join-Path $base $Profile)
    $saved = Join-Path $homeDir 'instalacion.json'
    $agreement = Join-Path $homeDir 'licencias'
    $programFiles = Resolve-LmPath ([Environment]::GetFolderPath('ProgramFiles'))
    $programBase = Resolve-LmPath (Join-Path $programFiles 'La Montana Comercial')
    $registry = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    $registrado = (Get-ItemProperty -LiteralPath $registry -Name InstallLocation -ErrorAction SilentlyContinue).InstallLocation
    $name = "LaMontana-$Profile"
    $servicio = Get-CimInstance Win32_Service -Filter "Name='$name'" -ErrorAction Stop
    $prior = $program = $null
    $code = 10
    $sameAgreement = $false
    $complete = $false
    if (Get-LmItem $saved) {
        $prior = [IO.File]::ReadAllText($saved) | ConvertFrom-Json
        if (!$prior.id -or [guid]$prior.id -eq [guid]::Empty) { throw 'No se pudo identificar la instalación anterior.' }
        $program = Resolve-LmProgram $programFiles $programBase $homeDir $name $prior $registrado $servicio
        $programBase = Split-Path -Parent $program
        $complete = $prior.version -and (Get-LmItem "$program\inventario.sha256")
        $sameAgreement = Test-Agreement $agreement $prior.id $Hash
        # Códigos de consulta para las páginas de perfil y licencia de NSIS.
        if ($complete) { $code = if ($sameAgreement) { 11 } else { 12 } } else {
            $code = if ($sameAgreement) { 13 } else { 14 }
        }
    }
    if (!$prior -and ($registrado -or $servicio)) {
        throw "Windows registra una instalación $Profile pero falta la ficha en $saved. Ubicación registrada: $registrado. Servicio: $($servicio.PathName)"
    }
    return @{Base=$base;Home=$homeDir;Saved=$saved;Agreement=$agreement;ProgramBase=$programBase;Program=$program;
        Prior=$prior;Code=$code;SameAgreement=$sameAgreement;Complete=$complete}
}

function Report-WizardError([string]$Detail) {
    $line = ($Detail -replace '\s+',' ').Trim()
    if ($line.Length -gt 350) { $line = $line.Substring(0,350) }
    $result = if ($line) { "error=$line" } else { 'errorPresentado=1' }
    try {
        [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'resultado.ini'),"[resultado]`r`n$result`r`n",[Text.Encoding]::Unicode)
    } catch { [Console]::Error.WriteLine($_.Exception.Message) }
}

function Remove-LocalProtocol($Profile,$Program) {
    $protocol='HKLM:\SOFTWARE\Classes\lamontana-'+$Profile.ToLowerInvariant()
    if (!(Test-Path -LiteralPath $protocol)) { return }
    $command=$null
    if (Test-Path -LiteralPath ($protocol+'\shell\open\command')) {
        $command=(Get-Item -LiteralPath ($protocol+'\shell\open\command')).GetValue('')
    }
    $label=(Get-Item -LiteralPath $protocol).GetValue('')
    if ($command -ieq ('"'+$Program+'\mantenimiento.exe" "%1"') -or
        (!$command -and $label -eq 'URL:Configuración local de La Montaña')) {
        Remove-Item -LiteralPath $protocol -Recurse
    }
}
function Register-Menu($Profile,$Program,$Url,$Version,[int]$ControlPort) {
    $label = "La Montaña - $Profile"
    $root = Join-Path ([Environment]::GetFolderPath('CommonPrograms')) $label
    [void][IO.Directory]::CreateDirectory($root)
    $shell = New-Object -ComObject WScript.Shell
    foreach ($dir in @($root,[Environment]::GetFolderPath('CommonDesktopDirectory'))) {
        $shortcut = $shell.CreateShortcut((Join-Path $dir "$label.url"))
        $shortcut.TargetPath = $Url; $shortcut.Save()
    }
    $helper = $shell.CreateShortcut((Join-Path $root 'Mantenimiento.lnk'))
    $helper.TargetPath = Join-Path $Program 'mantenimiento.exe'
    $helper.Arguments = $Profile+' Menu'
    $helper.IconLocation = "$Program\montana.ico"; $helper.Save()
    $protocol = 'HKLM:\SOFTWARE\Classes\lamontana-'+$Profile.ToLowerInvariant()
    $null = New-Item ($protocol+'\shell\open\command') -Force
    Set-Item -LiteralPath $protocol -Value 'URL:Configuración local de La Montaña'
    $null = New-ItemProperty $protocol -Name 'URL Protocol' -Value '' -Force
    $null = New-ItemProperty $protocol -Name ControlPort -Value $ControlPort -PropertyType DWord -Force
    Set-Item -LiteralPath ($protocol+'\shell\open\command') -Value ('"'+$Program+'\mantenimiento.exe" "%1"')
    $uninstall = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    $null = New-Item $uninstall -Force
    $props = @{DisplayName=$label;DisplayVersion=$Version;DisplayIcon="$Program\montana.ico";Publisher='YG Soluciones';InstallLocation=$Program;
        UninstallString=('"'+$Program+'\mantenimiento.exe" '+$Profile+' Desinstalar')}
    foreach ($key in $props.Keys) { $null = New-ItemProperty $uninstall -Name $key -Value $props[$key] -Force }
}

function Assert-InstalledRelease($Profile,$Program,$ProfileFile,$ExpectedVersion,$PackageInventory) {
    $profileVersion = ([IO.File]::ReadAllText($ProfileFile) | ConvertFrom-Json).version
    $key = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    $registered = Get-ItemProperty -LiteralPath $key
    if ($profileVersion -ne $ExpectedVersion -or $registered.DisplayVersion -ne $ExpectedVersion -or
        $registered.InstallLocation -ine $Program) {
        throw "Windows y la ficha del perfil deben registrar La Montaña $ExpectedVersion. Volvé a abrir el instalador y elegí Retomar, reparar o actualizar."
    }
    $expected = Read-LmPayloadInventory $PackageInventory
    $installed = Read-LmPayloadInventory (Join-Path $Program 'inventario.sha256')
    if ($installed.Count -ne $expected.Count) { throw 'El inventario instalado no coincide con el paquete. Volvé a ejecutar el instalador para reparar el programa.' }
    foreach ($relative in $expected.Keys) {
        if (!$installed.ContainsKey($relative) -or $installed[$relative] -ine $expected[$relative]) {
            throw "El inventario instalado no coincide con el paquete en $relative. Volvé a ejecutar el instalador para reparar el programa."
        }
    }
}

function Invoke-Assistant {
    $inventory = Join-Path $PSScriptRoot 'inventario-instalador.sha256'
    $package = [IO.File]::Exists($inventory)
    $admin = [Security.Principal.WindowsPrincipal]::new([Security.Principal.WindowsIdentity]::GetCurrent())
    if (!$admin.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        if (!$Perfil -or $package -or $Asistente) { throw 'Iniciá el instalador con permisos de administración de Windows.' }
        $p = Start-Process "$PSHOME\powershell.exe" -ArgumentList ('-STA -NoProfile -ExecutionPolicy RemoteSigned -WindowStyle Hidden -File "'+$PSCommandPath+'" -Perfil '+$Perfil+' -Accion '+$Accion) -Verb RunAs -PassThru -Wait
        return $p.ExitCode
    }
    if ($package -and !$Asistente) { throw 'Abrí el instalador de La Montaña para elegir la operación.' }
    if ($Asistente -and (!$package -or !$Perfil -or !$Operacion -or $Estado -notin 10..14)) { throw 'No se pudo iniciar la operación desde el instalador.' }
    if (!$Perfil) {
        $choice = Show-Page 'Perfil de La Montaña' 'Standard permite configurar un dominio público y un servidor de correo SMTP. Desarrollo incluye un buzón local para pruebas.' @(
          @{Key='perfil';Label='Perfil de instalación';Type='choice';Values=@('Standard','Desarrollo')})
        $Perfil = $choice.perfil
    }
    $name = "LaMontana-$Perfil"
    # Serializar ambos perfiles: dos asistentes no pueden reclamar una misma ruta.
    $lock = [Threading.Mutex]::new($false,'Global\YG-LaMontana-Instalador')
    try { $acquired = $lock.WaitOne(0) } catch [Threading.AbandonedMutexException] { $acquired=$true }
    if (!$acquired) { $lock.Dispose(); throw 'Ya hay un asistente de La Montaña abierto.' }
    $profileLock = [Threading.Mutex]::new($false,"Global\YG-LaMontana-Instalador-$Perfil")
    $profileAcquired = $false
    try {
        try { $profileAcquired = $profileLock.WaitOne(0) } catch [Threading.AbandonedMutexException] { $profileAcquired = $true }
        if (!$profileAcquired) { throw 'Ya hay un asistente abierto para este perfil.' }
        $state = Get-ProfileState $Perfil $Huella
        if ($Asistente -and $state.Code -ne $Estado) { throw 'La instalación cambió mientras el asistente estaba abierto. Cancelá y volvé a abrir el instalador.' }
        $base = $state.Base
        $homeDir = $state.Home
        $data = Join-Path $homeDir 'datos'
        $saved = $state.Saved
        $agreement = $state.Agreement
        $store = Join-Path $homeDir 'respaldos'
        $programBase = $state.ProgramBase
        $program = $state.Program
        $prior = $state.Prior
        $otroPerfil=if ($Perfil -eq 'Standard') { 'Desarrollo' } else { 'Standard' }
        $otroEstado=Get-ProfileState $otroPerfil $Huella
        if ($program -and $otroEstado.Program -and $otroEstado.Program -ieq $program) { throw "Ambos perfiles apuntan a $program." }
        foreach ($parent in @($base,$homeDir)) { if ([IO.Directory]::Exists($parent)) { Private-Directory $parent } }
        if (!$package -and (!$prior -or $PSScriptRoot -ine $program)) { throw 'Abrí el instalador comercial correspondiente a este equipo.' }
        if ($Asistente) { $op = $Operacion }
        elseif ($Accion -eq 'Desinstalar') { $op = 'Desinstalar' }
        else {
            $actions = [ordered]@{'Respaldar'='Respaldar';'Restaurar'='Restaurar';'Configurar red y correo'='Configurar';
                'Comprobar publicación y correo'='Comprobar';'Preparar impresoras y controladores'='Impresoras';'Iniciar o recuperar La Montaña'='Recuperar';'Desinstalar y conservar datos'='Desinstalar';'Desinstalar y borrar todos los datos'='BorrarTodo'}
            $label = (Show-Page "Mantenimiento · $Perfil" 'Usá el instalador comercial para reparar o actualizar La Montaña.' @(
                @{Key='op';Label='Operación';Type='choice';Values=@($actions.Keys)})).op
            $op = $actions[$label]
        }
        if (($op -eq 'Instalar' -and $prior) -or ($op -eq 'Reparar' -and !$prior) -or
            ($op -in @('Desinstalar','BorrarTodo') -and !$prior) -or
            ($op -notin @('Instalar','Reparar','Desinstalar','BorrarTodo') -and !$state.Complete)) { throw 'La operación elegida no está disponible para este perfil.' }

        if ($program -and $op -in @('Instalar','Reparar','Desinstalar','BorrarTodo') -and
            @(Get-Process -Name mantenimiento -ErrorAction SilentlyContinue | Where-Object { $_.Path -ieq (Join-Path $program 'mantenimiento.exe') }).Count) {
            throw 'Cerrá los avisos abiertos de Configuración o Mantenimiento de este perfil y volvé a intentar. El programa todavía está en uso.'
        }
        if ($op -eq 'BorrarTodo') {
            Remove-EntireProfile $state $Perfil
            return 0
        }
        if ($prior -and $op -ne 'Desinstalar') {
            $cfg = Read-Properties (Resolve-LmPath "$data\instalacion.properties")
            if ($cfg.id -ne $prior.id) { throw 'La configuración corresponde a otro servidor.' }
        }
        if ($op -eq 'Desinstalar') {
            $null = Show-Page 'Desinstalar La Montaña' "Windows detendrá el servicio y retirará el programa y sus accesos. Tu base, los acuerdos y los respaldos quedarán en $homeDir." @() 'Desinstalar'
            $script:WizardCanGoBack = $false
            Show-InstallationProgress 'Retirando el programa y sus accesos…'
            try { Remove-LmProfile $state $Perfil }
            catch {
                throw "La desinstalación del perfil $Perfil quedó pendiente. Volvé a abrir el instalador y elegí Desinstalar el programa y conservar los datos. $($_.Exception.Message)"
            } finally { Close-InstallationProgress }
            $remaining = if (Get-LmItem $program) {
                " Se conservaron los archivos no identificados por el inventario en $program."
            } else { '' }
            Message "Desinstalación finalizada. Los datos de la imprenta siguen en $homeDir.$remaining"
            return 0
        }
        if ($op -in @('Respaldar','Restaurar')) {
            if ($op -eq 'Restaurar') {
                $null = Resolve-LmPath $store
                if (![IO.Directory]::Exists($store)) { throw 'Todavía no hay respaldos del servidor.' }
                $copies = @(Get-ChildItem -LiteralPath $store -Directory | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'inventario.json') } | Sort-Object Name -Descending | ForEach-Object Name)
                if (!$copies.Count) { throw 'Todavía no hay respaldos del servidor.' }
                $selected = (Show-Page 'Restaurar la imprenta' 'Elegí la copia que querés recuperar. Se conservará la carpeta actual de datos.' @(
                    @{Key='copy';Label='Respaldo';Type='choice';Values=$copies}) 'Restaurar').copy
                $source = Join-Path $store $selected
                if ((Read-Properties "$source\datos\instalacion.properties").id -ne $prior.id) { throw 'El respaldo corresponde a otro servidor.' }
            }
            $script:WizardCanGoBack = $false
            Show-InstallationProgress $(if ($op -eq 'Respaldar') { 'Guardando el respaldo…' } else { 'Restaurando el respaldo…' })
            Private-Directory $store
            Stop-OwnedService $name $program $data
            try {
                if ($op -eq 'Respaldar') {
                    $dest = Join-Path $store ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
                    Backup-Installation $data $dest
                } else { $dest = Restore-Installation $data $source }
            } finally { Wait-LocalService $name $data }
            if ($op -eq 'Restaurar') {
                Register-RestoredMenu $Perfil $program $data $prior.version
            }
            Close-InstallationProgress
            if ($op -eq 'Respaldar') { Message "Guardamos el respaldo en $dest." }
            else { Message "Restauramos el respaldo elegido. Los datos previos se conservan en $dest." }
            return 0
        }
        if ($op -eq 'Configurar') {
            $file = Join-Path $data 'instalacion.properties'
            $previousConfig = $cfg
            $next = Read-Settings $Perfil $previousConfig
            $script:WizardCanGoBack = $false
            Show-InstallationProgress 'Aplicando los cambios de red y correo…'
            Apply-LmConfiguration $Perfil $program $data $previousConfig $next ([guid]::NewGuid().ToString())
            $entry = Get-Entry $next
            Register-Menu $Perfil $program $entry $prior.version $next.controlPuerto
            Close-InstallationProgress
            Message ("Servicios locales disponibles. Dirección elegida: $entry. Acceso local de recuperación: "+(Get-LocalEntry $next)+'. Podés comprobar HTTPS y el correo desde Mantenimiento.')
            return 0
        }
        if ($op -eq 'Recuperar') {
            if (Test-Path -LiteralPath (Join-Path $data 'configuracion-pausa')) {
                Assert-LmNoPrintJobs
                Stop-OwnedService $name $program $data
            }
            Wait-LocalService $name $data
            Message ('La Montaña está disponible. Acceso local: '+(Get-LocalEntry (Read-Properties (Join-Path $data 'instalacion.properties'))))
            return 0
        }
        if ($op -eq 'Impresoras') {
            . (Join-Path $PSScriptRoot 'impresion\preparar-windows.ps1')
            Prepare-LocalPrinters
            return 0
        }
        if ($op -eq 'Comprobar') {
            if (!$cfg.dominio -and !$cfg.origenProxy) { Message 'La vidriera de la imprenta usa la dirección local. La comprobación de HTTPS público requiere un dominio configurado.' }
            else {
                $health=Invoke-WebRequest -UseBasicParsing -Uri ((Get-Entry $cfg)+'health') -MaximumRedirection 0 -TimeoutSec 15
                if ($health.StatusCode -eq 200) { Message 'HTTPS responde desde este equipo con un certificado válido. La accesibilidad desde una red externa requiere una comprobación desde esa red.' }
            }
            $mailMode=Get-LmMailMode $cfg
            if ($mailMode -eq 'REAL') {
                $dest=(Show-Page 'Comprobar correo' 'Escribí el destinatario del mensaje de prueba que enviará el proveedor configurado.' @(@{Key='correo';Label='Dirección de prueba'})).correo
                $script:WizardCanGoBack = $false
                $resultado=Local-Api $cfg 'correo' @{destino=$dest}
                Message $resultado.mensaje
            } elseif ($mailMode -eq 'LOCAL') { Message "El correo usa el buzón local de pruebas en http://127.0.0.1:$($cfg.buzonPuerto)/. Los mensajes se guardan en esta PC y no llegan a destinatarios reales. Podés abrir el buzón desde Correo en Configuración." }
            else { Message 'El correo todavía no está configurado. Elegí correo real o buzón local en Configuración de La Montaña, o en Configurar red y correo de Mantenimiento.' }
            return 0
        }
        if (!$package -or $Version -notmatch '\A\d+\.\d+\.\d+\z' -or $Huella -notmatch '\A[a-f0-9]{64}\z' -or
            !(Get-LmItem "$PSScriptRoot\contenido.zip") -or (Get-LmSha256 "$PSScriptRoot\EULA.txt") -ne $Huella) { throw 'No se pudo verificar el paquete y su acuerdo de licencia.' }
        if ($prior -and $prior.version -and [version]$Version -lt [version]$prior.version) { throw 'Esta versión es anterior a la de tu instalación.' }
        if (($Aceptado -and $Aceptado -ne $Huella) -or (!$state.SameAgreement -and $Aceptado -ne $Huella)) {
            throw 'Confirmá que aceptás el acuerdo de licencia para instalar, reparar o actualizar La Montaña.'
        }
        if (!$prior) {
            $cfg=Read-Settings $Perfil
            $program=Resolve-LmPath (Join-Path $programBase $cfg.leaf)
            if ($otroEstado.Program -and $otroEstado.Program -ieq $program) { throw "La carpeta $program pertenece al perfil $otroPerfil." }
            if (([IO.Directory]::Exists($program) -and [IO.Directory]::GetFileSystemEntries($program).Length) -or (Get-Service $name -ErrorAction SilentlyContinue) -or ([IO.Directory]::Exists($homeDir) -and [IO.Directory]::GetFileSystemEntries($homeDir).Length)) { throw 'La carpeta o el servicio ya existen. Elegí un destino propio o revisá la instalación anterior.' }
            $script:WizardCanGoBack = $false
            Show-InstallationProgress "Preparando $program. Los datos se guardarán en $homeDir."
            Private-Directory $base
            Remove-LmEmptyDirectory $homeDir
            $initial = Join-Path $base ('.alta-' + [Guid]::NewGuid().ToString('N'))
            Private-Directory $initial
            try {
                if ($cfg.respaldo) {
                    Restore-NewProfileData "$initial\datos" $cfg
                }
                $cfg.Remove('respaldo')
                $prior=[pscustomobject]@{id=$cfg.id;carpeta=$cfg.leaf;version=$null}
                Record-Agreement "$initial\licencias" $prior.id $Version $Huella
                if (!(Test-Agreement "$initial\licencias" $cfg.id $Huella)) { throw 'No se pudo verificar el acuerdo aceptado.' }
                Private-Directory "$initial\datos"
                $cfg.Remove('leaf')
                Write-Properties "$initial\datos\instalacion.properties" $cfg
                [IO.File]::WriteAllText("$initial\instalacion.json",($prior|ConvertTo-Json),$utf8)
                [IO.Directory]::Move($initial,$homeDir)
            } finally { if ([IO.Directory]::Exists($initial)) { [IO.Directory]::Delete($initial,$true) } }
        } else {
            $script:WizardCanGoBack = $false
            Show-InstallationProgress 'Preparando la reparación o actualización…'
            if (!$state.SameAgreement) { Record-Agreement $agreement $prior.id $Version $Huella }
        }
        if (!(Test-Agreement $agreement $cfg.id $Huella)) { throw 'No se pudo verificar la aceptación para esta imprenta.' }
        [void][IO.Directory]::CreateDirectory($programBase)
        Show-InstallationProgress 'Preparando la instalación. Si ya existe una base, se hará un respaldo antes de actualizar.'
        $keys = Join-Path $homeDir 'claves-pagos'
        $keyFile = Resolve-LmPath (Join-Path $keys 'maestra')
        Assert-PaymentKey $keyFile
        if ($prior.version -and [version]$prior.version -ge [version]'0.4.7' -and !(Get-LmItem $keyFile)) {
            $null = Show-Page 'Falta la clave de Mercado Pago' 'Para conservar la vinculación, cancelá y recuperá el archivo maestra original en claves-pagos. Si continuás, se creará una nueva clave. El propietario deberá volver a vincular la cuenta y verificar el webhook antes de recibir pagos.' @() 'Generar clave y revincular'
        }
        $oldService = Get-Service $name -ErrorAction SilentlyContinue
        $wasRunning = $oldService -and $oldService.Status -eq 'Running'
        Stop-OwnedService $name $program $data
        try {
            $script:legacyMail=Prepare-LmLegacyMail $Perfil $program $data $cfg
            if ([IO.File]::Exists("$data\postgres\PG_VERSION")) {
                Private-Directory $store
                Backup-Installation $data (Join-Path $store ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff')))
            }
            Install-Payload $program $data "$PSScriptRoot\contenido.zip" $inventory { param($message) Show-InstallationProgress $message }
        } catch {
            if ($script:legacyMail) { Restore-LmLegacyMail $script:legacyMail; $script:legacyMail=$null }
            if ($wasRunning) { Start-Service $name }
            throw
        }
        Show-InstallationProgress 'Preparando el servicio y los permisos de Windows…'
        Register-LocalService $name $program $data
        Grant-Path $base "NT SERVICE\$name" 'RX' $false $false
        Grant-Path $homeDir "NT SERVICE\$name" 'RX' $false $false
        Grant-Path $program @("NT SERVICE\$name", '*S-1-5-32-545') 'RX' $true
        Protect-PaymentKey $keys $name
        Grant-Path $data "NT SERVICE\$name" 'M' $true
        $prior.version=$Version
        $prior.carpeta=Split-Path -Leaf $program
        $prior | Add-Member -NotePropertyName programa -NotePropertyValue $program -Force
        $updated = "$saved.$([guid]::NewGuid()).tmp"
        [IO.File]::WriteAllText($updated,($prior|ConvertTo-Json),$utf8)
        [IO.File]::Replace($updated,$saved,"$updated.bak")
        [IO.File]::Delete("$updated.bak")
        # Registrar la versión junto a la ficha, antes del arranque y de la entrega del primer acceso.
        Register-Menu $Perfil $program (Get-Entry $cfg) $Version $cfg.controlPuerto
        Wait-LocalService $name $data
        Complete-LmLegacyMail $script:legacyMail
        $script:legacyMail=$null
        Close-InstallationProgress
        $script:WizardReceipt = Confirm-Owner $cfg $Perfil $homeDir
        $localUrl = Get-LocalEntry $cfg
        if ($localUrl -notmatch '\Ahttp://(?:\d{1,3}\.){3}\d{1,3}:\d{1,5}/\z') { throw 'Revisá la dirección local de la vidriera.' }
        $response = Invoke-WebRequest -UseBasicParsing -Uri $localUrl -TimeoutSec 20 -MaximumRedirection 0
        if ($response.StatusCode -ne 200) { throw 'La vidriera local todavía no responde.' }
        $script:WizardEntry = Get-Entry $cfg
        Assert-InstalledRelease $Perfil $program $saved $Version $inventory
        return 0
    } finally {
        Close-InstallationProgress
        if ($profileAcquired) { $profileLock.ReleaseMutex() }
        $profileLock.Dispose()
        $lock.ReleaseMutex(); $lock.Dispose()
    }
}

if ($MyInvocation.InvocationName -eq '.') { return }

$interfaceReady = $false
$rc = 1
try {
    if (!$Consultar -and !$EntregarComprobante) {
        . "$PSScriptRoot\interfaz.ps1"
        if ($Asistente) { Initialize-Wizard $Asistente }
        $interfaceReady = $true
    }
    . "$PSScriptRoot\mantenimiento.ps1"
    . "$PSScriptRoot\operaciones.ps1"
    . "$PSScriptRoot\borrar-perfil.ps1"
    . "$PSScriptRoot\primer-acceso.ps1"
    if ($EntregarComprobante) {
        $result = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'resultado.ini'),[Text.Encoding]::Unicode)
        $match = [regex]::Match($result,'(?m)^comprobante=([0-9a-f-]{36})\r?$')
        if (!$match.Success) { throw 'Falta el identificador del comprobante.' }
        $rc = Send-OwnerReceipt $Perfil ([guid]::ParseExact($match.Groups[1].Value,'D'))
    } elseif ($Consultar) {
        if (!$Perfil -or $Asistente) { throw 'Elegí el perfil que querés consultar.' }
        $rc = (Get-ProfileState $Perfil $Huella).Code
    } else { $rc = Invoke-Assistant }
} catch [OperationCanceledException] {
    $rc = if ($Asistente -and $_.Exception.Data['WizardBack']) { 3 } else { 2 }
} catch {
    $rc = 1
    if ($interfaceReady) {
        if ($Asistente) {
            try {
                Message $_.Exception.Message 'La Montaña · Se requiere atención'
                Report-WizardError ''
            } catch { Report-WizardError $_.Exception.Message }
        } else { Message $_.Exception.Message 'La Montaña · Se requiere atención' }
    } else {
        if ($Asistente -or $Consultar) { Report-WizardError $_.Exception.Message }
        if (!$Asistente -and !$Consultar) {
            try {
                Add-Content -LiteralPath (Join-Path $env:LOCALAPPDATA 'LaMontana-mantenimiento.log') -Value ((Get-Date).ToString('s')+' Fallo al cargar Mantenimiento: '+$_.Exception.GetType().Name)
                Add-Type -AssemblyName System.Windows.Forms
                [void][Windows.Forms.MessageBox]::Show(('No se pudo abrir Mantenimiento. '+$_.Exception.Message),'La Montaña')
            } catch { }
        }
        [Console]::Error.WriteLine($_.Exception.Message)
    }
} finally {
    if ($Asistente -and !$Consultar -and (Get-Command Complete-Wizard -ErrorAction SilentlyContinue)) {
        try { Complete-Wizard $rc $script:WizardEntry }
        catch { $rc = 1; Report-WizardError $_.Exception.Message }
    }
}
exit [int]$rc
