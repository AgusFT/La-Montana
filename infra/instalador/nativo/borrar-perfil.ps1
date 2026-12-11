param(
    [ValidateSet('Standard','Desarrollo')][string]$PerfilComprobantes,
    [guid]$InstalacionComprobantes
)
$ErrorActionPreference = 'Stop'

function Get-LmDeletionItems([string]$Path) {
    $resolved = Resolve-LmPath $Path
    $root = Get-LmItem $resolved
    if (!$root) { return }
    if (!$root.PSIsContainer) { throw "Se esperaba una carpeta de la instalación en $resolved." }
    $pending = [Collections.Generic.Stack[string]]::new()
    $pending.Push($resolved)
    # Enumerar por nivel impide atravesar enlaces antes de validarlos.
    while ($pending.Count) {
        $directory = $pending.Pop()
        $folder = Get-LmItem $directory
        foreach ($item in $folder.EnumerateFileSystemInfos()) {
            if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) {
                throw "La ruta contiene un punto de reanálisis: $($item.FullName)"
            }
            if ($item -is [IO.DirectoryInfo]) { $pending.Push($item.FullName) }
            $item
        }
    }
}

function Remove-LmDirectoryContents([string]$Path,[string]$KeepFile='') {
    $items = @(Get-LmDeletionItems $Path)
    foreach ($item in $items | Sort-Object { $_.FullName.Length } -Descending) {
        if ($item.FullName -ieq $KeepFile) { continue }
        $null = Resolve-LmPath $item.FullName
        if ($item -is [IO.DirectoryInfo]) { [IO.Directory]::Delete($item.FullName) }
        else {
            [IO.File]::SetAttributes($item.FullName,($item.Attributes -band (-bnot [IO.FileAttributes]::ReadOnly)))
            [IO.File]::Delete($item.FullName)
        }
    }
}

function Remove-LmPersonalReceipts([string]$Profile,[guid]$Id) {
    foreach ($user in Get-CimInstance Win32_UserProfile | Where-Object { !$_.Special }) {
        $folder = Join-Path $user.LocalPath "AppData\Local\LaMontana\Primer acceso\$Profile\$Id"
        $folder = Resolve-LmPath $folder
        if (Get-LmItem $folder) {
            Remove-LmDirectoryContents $folder
            [IO.Directory]::Delete($folder)
        }
    }
}

function Remove-LmProtectedReceipts($State,[string]$Profile,[guid]$Id) {
    # SYSTEM tiene acceso al archivo privado por diseño. La tarea recibe solo
    # el perfil y el GUID, y ejecuta una copia protegida del código.
    $stage = New-LmStage $State.Home
    $task = 'LaMontana-BorrarComprobante-'+[guid]::NewGuid().ToString()
    $registered = $false
    try {
        foreach ($file in @('mantenimiento.ps1','borrar-perfil.ps1')) {
            [IO.File]::Copy((Join-Path $PSScriptRoot $file),(Join-Path $stage $file))
        }
        $arguments = '-NoLogo -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -File "'+
            (Join-Path $stage 'borrar-perfil.ps1')+'" -PerfilComprobantes '+$Profile+' -InstalacionComprobantes '+$Id
        $action = New-ScheduledTaskAction -Execute "$PSHOME\powershell.exe" -Argument $arguments -WorkingDirectory ([Environment]::SystemDirectory)
        $principal = New-ScheduledTaskPrincipal -UserId 'S-1-5-18' -LogonType ServiceAccount
        $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -ExecutionTimeLimit ([timespan]::FromMinutes(2))
        $null = Register-ScheduledTask -TaskName $task -Principal $principal -Action $action -Settings $settings
        $registered = $true
        Start-ScheduledTask -TaskName $task
        $limit = [datetime]::UtcNow.AddSeconds(120)
        do {
            Start-Sleep -Milliseconds 250
            $info = Get-ScheduledTaskInfo -TaskName $task
            $finished = $info.LastRunTime.Year -gt 2000 -and (Get-ScheduledTask -TaskName $task).State -eq 'Ready'
        } while (!$finished -and [datetime]::UtcNow -lt $limit)
        if (!$finished -or $info.LastTaskResult -ne 0) {
            throw 'No se pudieron eliminar los archivos personales de primer acceso. Cerrá el Bloc de notas y reintentá la desinstalación completa desde este instalador.'
        }
    } finally {
        if ($registered) {
            Stop-ScheduledTask -TaskName $task
            Unregister-ScheduledTask -TaskName $task -Confirm:$false
        }
        Remove-LmStage $stage
    }
}

function Remove-EntireProfile($State,[ValidateSet('Standard','Desarrollo')][string]$Profile) {
    $id = [guid]$State.Prior.id
    $program = $State.Program
    $data = Join-Path $State.Home 'datos'
    $saved = $State.Saved
    $label = "La Montaña - $Profile"
    $menu = Join-Path ([Environment]::GetFolderPath('CommonPrograms')) $label
    $shortcut = Join-Path ([Environment]::GetFolderPath('CommonDesktopDirectory')) "$label.url"
    $uninstall = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    $other = if ($Profile -eq 'Standard') { 'Desarrollo' } else { 'Standard' }
    $otherState = Get-ProfileState $other $Huella
    if ($otherState.Program -and $otherState.Program -ieq $program) { throw 'Los perfiles apuntan a la misma carpeta de programa. Revisá sus rutas antes de borrar.' }
    Assert-LmDisjoint @($program,$State.Home)
    if ((Get-LmItem $saved) -and ([IO.File]::ReadAllText($saved) | ConvertFrom-Json).id -ne $id) { throw 'La identidad de la instalación cambió.' }
    if ((Test-Path -LiteralPath $uninstall) -and (Get-ItemProperty -LiteralPath $uninstall).InstallLocation -ine $program) {
        throw 'El registro de Windows apunta a otra carpeta de programa.'
    }
    $description = "Vas a eliminar por completo el perfil $Profile. Se borrarán sus cuentas, clientes, pedidos, archivos, configuración, registros, respaldos locales y constancias. También se eliminará su archivo personal original de primer acceso. Las copias que hayas guardado en otras ubicaciones se administran desde esas ubicaciones.

Programa
$program

Datos y respaldos
$($State.Home)

Este borrado es permanente. Escribí BORRAR para confirmarlo."
    do {
        $answer = Show-Page "Borrar todos los datos · $Profile" $description @(@{Key='confirmacion';Label='Confirmación del borrado'}) 'Desinstalar y &borrar'
        $confirmed = $answer.confirmacion -ceq 'BORRAR'
        if (!$confirmed) { Message 'Escribí BORRAR para confirmar o elegí Cancelar.' }
    } while (!$confirmed)
    $script:WizardCanGoBack = $false
    Show-InstallationProgress "Eliminando el perfil $Profile y sus datos…"
    try {
        Invoke-LmMaintenance {
            Stop-OwnedService "LaMontana-$Profile" $program $data
            # Validar ambos árboles completos antes de empezar la eliminación.
            $null = @(Get-LmDeletionItems $program)
            $null = @(Get-LmDeletionItems $State.Home)
            Remove-LmProtectedReceipts $State $Profile $id
            if (Get-Service "LaMontana-$Profile" -ErrorAction SilentlyContinue) { Sc-Command @('delete',"LaMontana-$Profile") }
            Remove-LmDirectoryContents $program
            if (Get-LmItem $program) { [IO.Directory]::Delete($program) }
            # Conservar la identidad hasta el final permite retomar un borrado parcial.
            Remove-LmDirectoryContents $State.Home $saved
            foreach ($file in @((Join-Path $menu "$label.url"),(Join-Path $menu 'Mantenimiento.lnk'),$shortcut)) {
                $null = Resolve-LmPath $file
                [IO.File]::Delete($file)
            }
            if ((Get-LmItem $menu) -and ![IO.Directory]::GetFileSystemEntries($menu).Length) { [IO.Directory]::Delete($menu) }
            if (Test-Path -LiteralPath $uninstall) { Remove-Item -LiteralPath $uninstall }
            if (Get-Command Remove-LocalProtocol -ErrorAction SilentlyContinue) { Remove-LocalProtocol $Profile $program }
            [IO.File]::Delete($saved)
            try { [IO.Directory]::Delete($State.Home) }
            catch {
                # Restablecer solo la identidad si Windows impide quitar la raíz.
                if (Get-LmItem $State.Home) { [IO.File]::WriteAllText($saved,($State.Prior | ConvertTo-Json),[Text.UTF8Encoding]::new($false)) }
                throw
            }
        }
    } catch {
        throw "La eliminación del perfil $Profile quedó pendiente. Volvé a abrir el instalador y elegí Desinstalar el programa y borrar todos los datos. $($_.Exception.Message)"
    } finally { Close-InstallationProgress }
    Message "Se eliminaron el programa y los datos locales del perfil $Profile. Ya podés comenzar una instalación nueva."
}

if ($PerfilComprobantes) {
    try {
        if ([Security.Principal.WindowsIdentity]::GetCurrent().User.Value -ne 'S-1-5-18' -or $InstalacionComprobantes -eq [guid]::Empty) { exit 1 }
        . "$PSScriptRoot\mantenimiento.ps1"
        Remove-LmPersonalReceipts $PerfilComprobantes $InstalacionComprobantes
        exit 0
    } catch { exit 1 }
}
