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
        if ($item -is [IO.DirectoryInfo]) { Remove-LmEmptyDirectory $item.FullName }
        else { Remove-LmFileIfPresent $item.FullName }
    }
}

function Remove-LmPersonalReceipts([string]$Profile,[guid]$Id) {
    foreach ($user in Get-CimInstance Win32_UserProfile | Where-Object { !$_.Special }) {
        $folder = Join-Path $user.LocalPath "AppData\Local\LaMontana\Primer acceso\$Profile\$Id"
        $folder = Resolve-LmPath $folder
        if (Get-LmItem $folder) {
            Remove-LmDirectoryContents $folder
            Remove-LmEmptyDirectory $folder
            if (Get-LmItem $folder) { throw "Quedaron archivos personales en $folder." }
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

# Solo la tarea heredada conocida del Standard. No eliminar una tarea ajena
# por su nombre ni detener procesos de otro perfil que compartan ejecutable.
function Remove-LmLegacyMailTask([string]$Profile,[string]$Program) {
    if ($Profile -ne 'Standard') { return }
    $taskName = 'LaMontana-Mailpit-Standard'
    $task = Get-ScheduledTask -TaskName $taskName -TaskPath '\' -ErrorAction SilentlyContinue
    if (!$task) { return }
    $exe = Resolve-LmPath (Join-Path $Program 'correo\mailpit.exe')
    if (@($task.Actions).Count -ne 1 -or $task.Actions[0].Execute -ine $exe -or
        $task.Actions[0].Arguments -cne '--smtp 127.0.0.1:1025 --listen 127.0.0.1:8025' -or
        $task.Principal.UserId -notin @('SYSTEM','S-1-5-18','NT AUTHORITY\SYSTEM')) {
        throw 'La tarea de correo local no coincide con la instalación Standard. Se conservó sin cambios; revisala antes de desinstalar.'
    }
    Disable-ScheduledTask -TaskName $taskName -TaskPath '\' | Out-Null
    Stop-ScheduledTask -TaskName $taskName -TaskPath '\'
    Unregister-ScheduledTask -TaskName $taskName -TaskPath '\' -Confirm:$false
}

function Get-LmRuntimeProcesses([string]$Program) {
    $executables = @('servicio.exe','java\bin\java.exe','node\node.exe','clamav\clamd.exe',
        'correo\mailpit.exe','caddy\caddy.exe','pg\bin\postgres.exe','pg\bin\pg_ctl.exe','pg\bin\initdb.exe')
    $paths = @($executables | ForEach-Object { Resolve-LmPath (Join-Path $Program $_) })
    foreach ($process in Get-Process) {
        try {
            $path = try { $process.Path } catch { $null }
            if ($path -notin $paths) { continue }
            # Obtener un objeto fresco, abrir su handle y leer su imagen antes
            # de aceptarlo. Un PID reutilizado no identifica al proceso anterior.
            try { $current = [Diagnostics.Process]::GetProcessById($process.Id) }
            catch [ArgumentException] { continue }
            try {
                $null = $current.Handle
                if ($current.MainModule.FileName -in $paths) { $current }
                else { $current.Dispose() }
            } catch {
                $exited = $current.HasExited
                $current.Dispose()
                if (!$exited) { throw }
            }
        } finally { $process.Dispose() }
    }
}

function Stop-LmRuntimeProcesses([string]$Program) {
    # SCM detiene el supervisor primero. Dar tiempo a que el Job Object libere
    # sus hijos. Una tarea antigua o un Mailpit manual pueden quedar fuera del Job.
    $deadline = [datetime]::UtcNow.AddSeconds(10)
    do {
        $running = @(Get-LmRuntimeProcesses $Program)
        if (!$running.Count) { return }
        if ([datetime]::UtcNow -ge $deadline) { break }
        foreach ($process in $running) { $process.Dispose() }
        Start-Sleep -Milliseconds 250
    } while ($true)
    try {
        foreach ($process in @($running | Sort-Object { if ($_.Path -like '*\pg\*') { 0 } else { 1 } })) {
            try {
                if ($process.HasExited) { continue }
                # Fijar el handle antes de revalidar la ruta (evitar reutilización de PID).
                $null = $process.Handle
                $exe = $process.Path
                if (!$exe -or !$exe.StartsWith($Program+'\',[StringComparison]::OrdinalIgnoreCase)) { throw 'No se pudo verificar el proceso restante.' }
                $relative = $exe.Substring($Program.Length+1)
                # Nunca forzar PostgreSQL: puede contener escrituras pendientes.
                if ($relative -like 'pg\*' -or $relative -ieq 'servicio.exe') {
                    throw "El proceso $exe sigue activo. Cerrá correctamente el servicio o la base antes de continuar."
                }
                if ($relative -in @('java\bin\java.exe','node\node.exe','clamav\clamd.exe','correo\mailpit.exe','caddy\caddy.exe')) {
                    $process.Kill()
                    if (!$process.WaitForExit(5000)) { throw "El proceso $exe todavía está activo." }
                }
            } catch {
                if (!$process.HasExited) { throw }
            }
        }
    } finally { foreach ($process in $running) { $process.Dispose() } }
}

function Get-LmProfileAccessPaths([string]$Profile,[string]$MenuBase=([Environment]::GetFolderPath('CommonPrograms','DoNotVerify')),
    [string]$Desktop=([Environment]::GetFolderPath('CommonDesktopDirectory','DoNotVerify'))) {
    $label = "La Montaña - $Profile"
    $menu = Join-Path (Resolve-LmPath $MenuBase) $label
    $files = @((Join-Path $menu "$label.url"),(Join-Path $menu 'Mantenimiento.lnk'),(Join-Path (Resolve-LmPath $Desktop) "$label.url"))
    foreach ($file in $files) {
        $item = Get-LmItem (Resolve-LmPath $file)
        if ($item -and $item.PSIsContainer) { throw "Se esperaba un acceso directo: $file" }
    }
    return @{Menu=$menu;Files=$files}
}

function Remove-LmProfileAccessFiles($Access) {
    foreach ($file in $Access.Files) { Remove-LmFileIfPresent $file }
    Remove-LmEmptyDirectory $Access.Menu
}

function Assert-LmUninstallOwnership($State,[string]$Profile) {
    $id = [guid]$State.Prior.id
    if ($id -eq [guid]::Empty -or !$State.Program) { throw 'Falta una identidad válida de instalación.' }
    $other = if ($Profile -eq 'Standard') { 'Desarrollo' } else { 'Standard' }
    $otherState = Get-ProfileState $other $Huella
    $paths = @($State.Program,$State.Home,$otherState.Home)
    if ($otherState.Program) { $paths += $otherState.Program }
    Assert-LmDisjoint $paths
    $saved = Get-LmItem (Resolve-LmPath $State.Saved)
    if (!$saved -or [guid]([IO.File]::ReadAllText($State.Saved) | ConvertFrom-Json).id -ne $id) { throw 'La identidad de la instalación cambió.' }
    $uninstall = "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaNativa-$Profile"
    if (Test-Path -LiteralPath $uninstall) {
        $registered = Get-ItemProperty -LiteralPath $uninstall
        if (($registered.InstallLocation -and (Resolve-LmPath $registered.InstallLocation) -ine $State.Program) -or
            ($registered.UninstallString -and $registered.UninstallString -ine ('"'+$State.Program+'\mantenimiento.exe" '+$Profile+' Desinstalar'))) {
            throw 'El registro de Windows apunta a otra carpeta de programa.'
        }
    }
    return $uninstall
}

# Las fichas antiguas pueden depender del registro o del servicio para
# encontrar la ruta real. Dejarla registrada antes de retirar esas referencias.
function Save-LmUninstallProgram($State) {
    if ($State.Prior.programa -ieq $State.Program) { return }
    $State.Prior | Add-Member -NotePropertyName programa -NotePropertyValue $State.Program -Force
    $temp = "$($State.Saved).$([guid]::NewGuid().ToString('N')).tmp"
    try {
        [IO.File]::WriteAllText($temp,($State.Prior | ConvertTo-Json),[Text.UTF8Encoding]::new($false))
        [IO.File]::Replace($temp,$State.Saved,"$temp.bak")
        Remove-LmFileIfPresent "$temp.bak"
    } finally { Remove-LmFileIfPresent $temp }
}

function Remove-LmProfile($State,[ValidateSet('Standard','Desarrollo')][string]$Profile,[switch]$AllData) {
    Invoke-LmMaintenance {
        $uninstall = Assert-LmUninstallOwnership $State $Profile
        $access = Get-LmProfileAccessPaths $Profile
        $program = $State.Program
        $data = Join-Path $State.Home 'datos'
        # Validar antes de modificar: no seguir enlaces ni cruzar perfiles.
        if ($AllData) {
            $null = @(Get-LmDeletionItems $program)
            $null = @(Get-LmDeletionItems $State.Home)
        }
        Save-LmUninstallProgram $State
        $name = "LaMontana-$Profile"
        Stop-OwnedService $name $program $data -Retiring
        Remove-LmLegacyMailTask $Profile $program
        Stop-LmRuntimeProcesses $program
        if ($AllData) { Remove-LmProtectedReceipts $State $Profile ([guid]$State.Prior.id) }
        # No quitar el servicio hasta confirmar que los procesos están detenidos.
        Remove-LmOwnedService $name $program $data
        # El acceso directo al mantenimiento puede haber iniciado PowerShell desde
        # el propio programa. Soltar el directorio antes de eliminarlo.
        Set-Location -LiteralPath ([Environment]::SystemDirectory)
        [Environment]::CurrentDirectory = [Environment]::SystemDirectory
        if ($AllData) {
            Remove-LmDirectoryContents $program
            Remove-LmEmptyDirectory $program
            if (Get-LmItem $program) { throw "Quedaron archivos en $program." }
            Remove-LmDirectoryContents $State.Home $State.Saved
            if (@([IO.Directory]::GetFileSystemEntries($State.Home) | Where-Object { $_ -ine $State.Saved }).Count) {
                throw "Quedaron archivos en $($State.Home)."
            }
        } else {
            Remove-LmInstalledPayload $program
        }
        Remove-LmProfileAccessFiles $access
        Remove-LocalProtocol $Profile $program
        if (Test-Path -LiteralPath $uninstall) { Remove-Item -LiteralPath $uninstall }
        if ($AllData) {
            # La ficha se deja para el final, cuando no queda nada por retirar.
            Remove-LmFileIfPresent $State.Saved
            try {
                Remove-LmEmptyDirectory $State.Home
                if (Get-LmItem $State.Home) { throw "Quedaron archivos en $($State.Home)." }
            } catch {
                if (Get-LmItem $State.Home) { [IO.File]::WriteAllText($State.Saved,($State.Prior | ConvertTo-Json),[Text.UTF8Encoding]::new($false)) }
                throw
            }
        }
    } -AllowInterrupted
}

function Remove-EntireProfile($State,[ValidateSet('Standard','Desarrollo')][string]$Profile) {
    $program = $State.Program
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
        Remove-LmProfile $State $Profile -AllData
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
