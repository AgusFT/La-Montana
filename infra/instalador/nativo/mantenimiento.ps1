# Compatibilidad: Windows PowerShell 5.1. Cargar mediante dot-source.

function Assert-LmComponent([string] $Name) {
    if (-not $Name -or $Name -match '[<>:"/\\|?*\x00-\x1F]|[ .]$' -or
        ($Name.Split('.')[0].TrimEnd() -match '^(CON|PRN|AUX|NUL|CONIN\$|CONOUT\$|COM[1-9¹²³]|LPT[1-9¹²³])$')) {
        throw "Componente de ruta no permitido: $Name"
    }
}

function Get-LmItem([string] $Path, [string] $Name = '') {
    try {
        $item = Get-Item -LiteralPath $Path -Force -ErrorAction Stop
    } catch [System.Management.Automation.ItemNotFoundException] {
        # La ausencia de cualquier antecesor también es ausencia del archivo.
        # No tratar errores de permisos como si no existiera.
        try { [void][IO.File]::GetAttributes($Path) }
        catch [IO.FileNotFoundException] { return }
        catch [IO.DirectoryNotFoundException] { return }
        throw
    }
    if ($null -eq $item) {
        # En Windows PowerShell 5.1, un nombre ausente con corchetes puede no producir ItemNotFound.
        try { [void][IO.File]::GetAttributes($Path) }
        catch [IO.FileNotFoundException] { return }
        catch [IO.DirectoryNotFoundException] { return }
        throw "No se pudo identificar el elemento existente: $Path"
    }
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        throw "La ruta contiene un punto de reanálisis: $Path"
    }
    if ($Name -and $item.Name -ine $Name) {
        throw "La ruta usa un alias del nombre real: $Path"
    }
    return $item
}

function Resolve-LmPath([string] $Path, [switch] $External) {
    if ($Path -notmatch '^[a-zA-Z]:\\[^\\]') {
        throw "Se requiere una ruta absoluta en una unidad local: $Path"
    }
    $Path = $Path.TrimEnd('\')
    $root = $Path.Substring(0, 3)
    $item = Get-LmItem $root
    if (-not $item -or -not $item.PSIsContainer) {
        throw "No se puede acceder a la unidad: $root"
    }
    if ($External) {
        if ([IO.DriveInfo]::new($root).DriveType -eq [IO.DriveType]::Network) {
            throw "No se admiten unidades de red: $root"
        }
        $substitutions = & (Join-Path ([Environment]::SystemDirectory) 'subst.exe')
        if ($LASTEXITCODE -ne 0) { throw 'No se pudieron verificar las unidades sustituidas.' }
        if ($substitutions -match ('^' + [regex]::Escape($root) + ':\s*=>')) {
            throw "No se admiten unidades sustituidas: $root"
        }
    }
    $resolved = $root
    foreach ($component in $Path.Substring(3).Split('\')) {
        Assert-LmComponent $component
        $resolved = [IO.Path]::Combine($resolved, $component)
        if ($item) {
            if (-not $item.PSIsContainer) { throw "Se esperaba una carpeta: $($item.FullName)" }
            $item = Get-LmItem $resolved $component
            if ($item) { $resolved = $item.FullName }
        }
    }
    return $resolved
}

# Cruza la ficha de datos con las dos ubicaciones registradas por Windows.
function Resolve-LmProgram($programFiles,$programBase,$homeDir,$name,$prior,$registrado,$servicio) {
    Assert-LmComponent $prior.carpeta
    $program = Resolve-LmPath (Join-Path $programBase $prior.carpeta)
    $candidatas = @()
    if ($prior.PSObject.Properties['programa']) { $candidatas += Resolve-LmPath $prior.programa }
    elseif (Get-LmItem $program) { $candidatas += $program }
    if ($registrado) { $candidatas += Resolve-LmPath $registrado }
    if ($servicio) {
        if ($servicio.StartName -ine "NT SERVICE\$name" -or
            $servicio.PathName -notmatch '^"([^"]+)\\servicio\.exe"\s+(\S+)\s+"([^"]+)"\s+"([^"]+)"$') {
            throw "El servicio $name no identifica una instalación de este perfil."
        }
        $exeDir,$serviceName,$dir,$dataDir=$Matches[1],$Matches[2],$Matches[3],$Matches[4]
        if ($serviceName -ine $name -or $exeDir -ine $dir -or (Resolve-LmPath $dataDir) -ine (Join-Path $homeDir 'datos')) {
            throw "Las rutas del servicio $name no coinciden con el perfil. Programa: $dir. Datos: $dataDir."
        }
        $candidatas += Resolve-LmPath $dir
    }
    $destinos = @($candidatas | Sort-Object -Unique)
    if ($destinos.Count -gt 1) { throw ("Las ubicaciones de $name no coinciden: "+($destinos -join ' / ')) }
    if ($destinos.Count) {
        $program = $destinos[0]
        $programBase = Split-Path -Parent $program
        if ((Split-Path -Parent $programBase) -ine $programFiles) { throw "Destino fuera de las carpetas de programa de Windows: $program" }
        if ($registrado -and !$servicio -and !$prior.programa -and (Split-Path -Leaf $program) -ine $prior.carpeta) {
            throw "El registro indica $registrado y el perfil indica $($prior.carpeta). Revisá qué instalación corresponde."
        }
    }
    return $program
}

function Assert-LmDisjoint([string[]] $Paths) {
    for ($i = 0; $i -lt $Paths.Count; $i++) {
        for ($j = $i + 1; $j -lt $Paths.Count; $j++) {
            $left = $Paths[$i] + '\'
            $right = $Paths[$j] + '\'
            if ($left.StartsWith($right, [StringComparison]::OrdinalIgnoreCase) -or
                $right.StartsWith($left, [StringComparison]::OrdinalIgnoreCase)) {
                throw "Las rutas se superponen: $($Paths[$i]) y $($Paths[$j])"
            }
        }
    }
}

function Assert-LmRelativePath([string] $Path) {
    foreach ($component in $Path.Split('/')) { Assert-LmComponent $component }
}

function Get-LmChildPath([string] $Root, [string] $Relative) {
    return [IO.Path]::Combine($Root, $Relative.Replace('/', '\'))
}

function Get-LmSha256([string] $Path) {
    $stream = [IO.File]::OpenRead($Path)
    try {
        $sha = [Security.Cryptography.SHA256]::Create()
        try { return [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '') }
        finally { $sha.Dispose() }
    } finally { $stream.Dispose() }
}

function Read-LmUtf8([string] $Path) {
    return [Text.UTF8Encoding]::new($false, $true).GetString([IO.File]::ReadAllBytes($Path)).TrimStart([char]0xFEFF)
}

function Read-LmPayloadInventory([string] $Path) {
    $inventory = [Collections.Generic.Dictionary[string, string]]::new([StringComparer]::OrdinalIgnoreCase)
    $reader = [IO.StringReader]::new((Read-LmUtf8 $Path))
    try {
        while ($null -ne ($line = $reader.ReadLine())) {
            if ($line -notmatch '\A([A-Fa-f0-9]{64})  (.+)\z') { throw 'Línea de inventario de programa inválida.' }
            $hash = $Matches[1]
            $relative = $Matches[2]
            Assert-LmRelativePath $relative
            if ($relative.Split('/')[0] -ieq 'inventario.sha256' -or $inventory.ContainsKey($relative)) {
                throw "Ruta reservada o duplicada en el inventario: $relative"
            }
            $inventory.Add($relative, $hash)
        }
    } finally {
        $reader.Dispose()
    }
    if ($inventory.Count -eq 0) { throw 'El inventario de programa está vacío.' }
    return ,$inventory
}

function New-LmStage([string] $Target, [IO.DirectoryInfo] $InheritFrom = $null) {
    $parent = [IO.Path]::GetDirectoryName($Target)
    if (-not [IO.Directory]::Exists($parent)) { throw "Debe existir la carpeta contenedora: $parent" }
    $drive = [IO.DriveInfo]::new([IO.Path]::GetPathRoot($Target))
    if ($drive.DriveFormat -notin @('NTFS', 'ReFS')) {
        throw "El destino de mantenimiento requiere un volumen con ACL persistente: $($drive.Name)"
    }
    $stage = Join-Path $parent ('.lamontana-' + [Guid]::NewGuid().ToString('N'))
    $security = [Security.AccessControl.DirectorySecurity]::new()
    if ($InheritFrom) {
        $access = [Security.AccessControl.AccessControlSections]::Access
        $acl = Get-Acl -LiteralPath $InheritFrom.FullName -ErrorAction Stop
        $acl.SetAccessRuleProtection($true, $true)
        $security.SetSecurityDescriptorSddlForm($acl.GetSecurityDescriptorSddlForm($access), $access)
    } else {
        $security.SetAccessRuleProtection($true, $false)
        $security.SetOwner([Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))
        foreach ($principal in ('S-1-5-18', 'S-1-5-32-544')) {
            $sid = [Security.Principal.SecurityIdentifier]::new($principal)
            $rule = [Security.AccessControl.FileSystemAccessRule]::new(
                $sid, 'FullControl', 'ContainerInherit, ObjectInherit', 'None', 'Allow')
            $security.AddAccessRule($rule)
        }
    }

    $null = [IO.Directory]::CreateDirectory($stage, $security)
    return $stage
}

function Remove-LmStage([string] $Path) {
    if ($Path -and [IO.Directory]::Exists($Path)) {
        try {
            [IO.Directory]::Delete($Path, $true)
        } catch {
            Write-Warning "No se pudo limpiar la carpeta temporal $Path. $($_.Exception.Message)"
        }
    }
}

function Invoke-LmMaintenance([scriptblock] $Work, [switch] $AllowInterrupted) {
    $mutex = [Threading.Mutex]::new($false, 'Global\LaMontana.Mantenimiento')
    $locked = $false
    try {
        try {
            $locked = $mutex.WaitOne(0)
        } catch [Threading.AbandonedMutexException] {
            $locked = $true
            if (!$AllowInterrupted) { throw 'La operación anterior se interrumpió. Revisá los archivos y las carpetas .lamontana-* antes de continuar.' }
        }
        if (-not $locked) { throw 'Ya hay una operación de mantenimiento en ejecución.' }
        & $Work
    } finally {
        if ($locked) { $mutex.ReleaseMutex() }
        $mutex.Dispose()
    }
}

function Expand-LmPayload([string] $Zip, [string] $Stage, $Inventory, [scriptblock] $Notify) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction Stop
    $seenFiles = [Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    $seenDirectories = [Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    $expectedDirectories = [Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    foreach ($path in $Inventory.Keys) {
        $parent = $path
        while ($parent.Contains('/')) {
            $parent = $parent.Substring(0, $parent.LastIndexOf('/'))
            if ($Inventory.ContainsKey($parent)) { throw "Una ruta del inventario es archivo y carpeta: $parent" }
            if (!$expectedDirectories.Add($parent)) { break }
        }
    }
    $archive = [IO.Compression.ZipFile]::OpenRead($Zip)
    try {
        foreach ($entry in $archive.Entries) {
            $relative = $entry.FullName
            if ($relative.EndsWith('/')) {
                $relative = $relative.Substring(0, $relative.Length - 1)
                Assert-LmRelativePath $relative
                if ($entry.Length -ne 0 -or -not $expectedDirectories.Contains($relative) -or -not $seenDirectories.Add($relative)) {
                    throw "Carpeta inesperada o duplicada en el ZIP: $relative"
                }
                continue
            }
            Assert-LmRelativePath $relative
            if (-not $Inventory.ContainsKey($relative) -or -not $seenFiles.Add($relative)) {
                throw "Archivo inesperado o duplicado en el ZIP: $relative"
            }
            if ($Notify -and $seenFiles.Count % 75 -eq 1) {
                & $Notify "Verificando archivos del paquete ($($seenFiles.Count) de $($Inventory.Count))…"
            }
            $targetPath = Get-LmChildPath $Stage $relative
            # El stage es privado y cada recurso se crea como archivo ordinario.
            if ($relative.Contains('~')) { $null = Resolve-LmPath $targetPath }
            $null = [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($targetPath))
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $targetPath, $false)
            if ((Get-LmSha256 $targetPath) -ne $Inventory[$relative]) {
                throw "El SHA-256 del ZIP no coincide con el inventario: $relative"
            }
        }
        if ($seenFiles.Count -ne $Inventory.Count) { throw 'Faltan archivos del inventario en el ZIP.' }
    } finally {
        $archive.Dispose()
    }
}

function Get-LmPayloadItem([string] $ProgramDir, [string] $Relative, $Directories) {
    $path = Get-LmChildPath $ProgramDir $Relative
    $parent = [IO.Path]::GetDirectoryName($path)
    $pending = [Collections.Generic.Stack[string]]::new()
    while (-not $Directories.ContainsKey($parent)) {
        $pending.Push($parent)
        $parent = [IO.Path]::GetDirectoryName($parent)
    }
    $exists = $Directories[$parent]
    while ($pending.Count -gt 0) {
        $parent = $pending.Pop()
        if ($exists) {
            $item = Get-LmItem $parent ([IO.Path]::GetFileName($parent))
            if ($item -and -not $item.PSIsContainer) { throw "Se esperaba una carpeta: $parent" }
            $exists = $null -ne $item
        }
        $Directories.Add($parent, $exists)
    }
    if ($exists) { return Get-LmItem $path ([IO.Path]::GetFileName($path)) }
}

function Set-LmPayload([string] $ProgramDir, [string] $Stage, $NewInventory, [ref] $RetainStage, [scriptblock] $Notify) {
    $inventoryName = 'inventario.sha256'
    $installed = Get-LmChildPath $ProgramDir $inventoryName
    $program = Get-LmItem $ProgramDir
    if ($program -and -not $program.PSIsContainer) { throw "Se esperaba una carpeta: $ProgramDir" }
    $directories = [Collections.Generic.Dictionary[string, bool]]::new([StringComparer]::OrdinalIgnoreCase)
    $directories.Add($ProgramDir, ($null -ne $program))
    $oldInventory = [Collections.Generic.Dictionary[string, string]]::new([StringComparer]::OrdinalIgnoreCase)
    $previous = Get-LmItem $installed $inventoryName
    if ($previous) {
        if ($previous.PSIsContainer) { throw 'El inventario de programa instalado debe ser un archivo.' }
        $oldInventory = Read-LmPayloadInventory $installed
    }
    if (-not $previous -and -not $NewInventory) { return }

    $previousFiles = [Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    foreach ($relative in $oldInventory.Keys) {
        $item = Get-LmPayloadItem $ProgramDir $relative $directories
        if (-not $item) { continue }
        if ($item.PSIsContainer) { throw "Una carpeta ocupa la ruta del archivo instalado: $relative" }
        if (-not $NewInventory -and (Get-LmSha256 $item.FullName) -ne $oldInventory[$relative]) {
            throw "El archivo instalado cambió desde su registro en el inventario: $relative"
        }
        $null = $previousFiles.Add($relative)
    }
    if ($NewInventory) {
        foreach ($relative in $NewInventory.Keys) {
            if ($oldInventory.ContainsKey($relative)) { continue }
            if (Get-LmPayloadItem $ProgramDir $relative $directories) {
                throw "La ruta de destino ya pertenece a otro archivo o carpeta: $relative"
            }
        }
    }
    if ($previous) { $null = $previousFiles.Add($inventoryName) }

    $saved = Join-Path $Stage anterior
    $incoming = Join-Path $Stage programa
    $moves = [Collections.Generic.List[object]]::new()
    $newFiles = [Collections.Generic.List[string]]::new()
    $created = [Collections.Generic.List[string]]::new()
    try {
        foreach ($relative in $previousFiles) {
            $from = Get-LmChildPath $ProgramDir $relative
            $to = Get-LmChildPath $saved $relative
            $null = [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($to))
            [IO.File]::Move($from, $to)
            $moves.Add(@{ From = $from; To = $to })
        }
        if ($NewInventory) {
            foreach ($relative in @($NewInventory.Keys) + @($inventoryName)) {
                if ($Notify -and $newFiles.Count % 75 -eq 0) {
                    & $Notify "Instalando archivos ($($newFiles.Count) de $($NewInventory.Count))…"
                }
                $from = Get-LmChildPath $incoming $relative
                $to = Get-LmChildPath $ProgramDir $relative
                $missing = [Collections.Generic.Stack[string]]::new()
                $parent = [IO.Path]::GetDirectoryName($to)
                while (-not [IO.Directory]::Exists($parent)) {
                    $missing.Push($parent)
                    $parent = [IO.Path]::GetDirectoryName($parent)
                }
                while ($missing.Count -gt 0) {
                    $directory = $missing.Pop()
                    $null = [IO.Directory]::CreateDirectory($directory)
                    $created.Add($directory)
                }
                Copy-LmFile $from $to $newFiles
            }
        }
    } catch {
        $cause = $_
        $recovery = @()
        for ($i = $newFiles.Count - 1; $i -ge 0; $i--) {
            try { [IO.File]::Delete($newFiles[$i]) } catch { $recovery += $_.Exception.Message }
        }
        for ($i = $moves.Count - 1; $i -ge 0; $i--) {
            try {
                [IO.File]::Move($moves[$i].To, $moves[$i].From)
            } catch {
                $recovery += $_.Exception.Message
            }
        }
        for ($i = $created.Count - 1; $i -ge 0; $i--) {
            try { [IO.Directory]::Delete($created[$i]) } catch { $recovery += $_.Exception.Message }
        }
        if ($recovery.Count -gt 0) {
            $RetainStage.Value = $true
            throw "Falló la actualización y no se pudo revertir por completo. Se conservó $Stage. $($cause.Exception.Message) $($recovery -join ' | ')"
        }
        throw $cause
    }
}

function Install-Payload([string] $ProgramDir, [string] $DataDir, [string] $Zip, [string] $Manifest, [scriptblock] $Notify) {
    Invoke-LmMaintenance {
        $ProgramDir = Resolve-LmPath $ProgramDir -External
        $DataDir = Resolve-LmPath $DataDir -External
        $Zip = Resolve-LmPath $Zip -External
        $Manifest = Resolve-LmPath $Manifest -External
        Assert-LmDisjoint @($ProgramDir, $DataDir, $Zip, $Manifest)
        $inventory = Read-LmPayloadInventory $Manifest
        $stage = New-LmStage $ProgramDir
        $retainStage = $false
        try {
            $incoming = Join-Path $stage programa
            $null = [IO.Directory]::CreateDirectory($incoming)
            Expand-LmPayload $Zip $incoming $inventory $Notify
            $manifestLines = @($inventory.Keys | Sort-Object | ForEach-Object { "$($inventory[$_])  $_" })
            [IO.File]::WriteAllLines((Join-Path $incoming 'inventario.sha256'), [string[]]$manifestLines, [Text.UTF8Encoding]::new($false))
            if (!(Get-LmItem $ProgramDir)) {
                # La carpeta temporal ya contiene el inventario completo y está en el volumen de destino.
                if ($Notify) { & $Notify 'Activando los archivos verificados…' }
                [IO.Directory]::Move($incoming, $ProgramDir)
            } else {
                Set-LmPayload $ProgramDir $stage $inventory ([ref]$retainStage) $Notify
            }
        } finally {
            if (-not $retainStage) { Remove-LmStage $stage }
        }
    }
}

# El archivo y todos sus antecesores deben ser ordinarios. Ausencia no es error,
# incluso cuando Windows ya eliminó el directorio contenedor.
function Remove-LmFileIfPresent([string] $Path) {
    $Path = Resolve-LmPath $Path
    for ($attempt = 0; $attempt -lt 10; $attempt++) {
        $item = Get-LmItem $Path
        if (!$item) { return }
        if ($item.PSIsContainer) { throw "Se esperaba un archivo: $Path" }
        try {
            if ($item.Attributes -band [IO.FileAttributes]::ReadOnly) {
                [IO.File]::SetAttributes($Path, ($item.Attributes -band (-bnot [IO.FileAttributes]::ReadOnly)))
            }
            [IO.File]::Delete($Path)
            return
        } catch {
            $cause = $_.Exception.GetBaseException()
            if ($cause -is [IO.DirectoryNotFoundException] -or $cause -is [IO.FileNotFoundException]) { return }
            if ($cause -isnot [IO.IOException] -and $cause -isnot [UnauthorizedAccessException]) { throw }
            if ($attempt -eq 9) { throw "No se pudo retirar $Path. Cerrá el programa que lo esté usando y reintentá. $($cause.Message)" }
            Start-Sleep -Milliseconds 500
            $null = Resolve-LmPath $Path
        }
    }
}

function Remove-LmEmptyDirectory([string] $Path) {
    $Path = Resolve-LmPath $Path
    $item = Get-LmItem $Path
    if (!$item) { return }
    if (!$item.PSIsContainer) { throw "Se esperaba una carpeta: $Path" }
    if (![IO.Directory]::GetFileSystemEntries($Path).Length) {
        try { [IO.Directory]::Delete($Path) }
        catch { if (Get-LmItem $Path) { throw } }
    }
}

# Borrado reanudable: conservar el inventario hasta retirar todos sus archivos.
# A diferencia de la actualización, no mover ejecutables a una carpeta temporal.
function Remove-LmInstalledPayload([string] $ProgramDir) {
    $ProgramDir = Resolve-LmPath $ProgramDir -External
    $manifest = Join-Path $ProgramDir 'inventario.sha256'
    if (!(Get-LmItem $manifest)) {
        Remove-LmEmptyDirectory $ProgramDir
        return
    }
    $inventory = Read-LmPayloadInventory $manifest
    $directories = [Collections.Generic.Dictionary[string, bool]]::new([StringComparer]::OrdinalIgnoreCase)
    $directories.Add($ProgramDir, $true)
    $files = [Collections.Generic.List[string]]::new()
    foreach ($relative in $inventory.Keys) {
        $item = Get-LmPayloadItem $ProgramDir $relative $directories
        if (!$item) { continue }
        if ($item.PSIsContainer -or (Get-LmSha256 $item.FullName) -ne $inventory[$relative]) {
            throw "El archivo instalado cambió desde su registro en el inventario: $relative"
        }
        $files.Add($item.FullName)
    }
    foreach ($file in $files) { Remove-LmFileIfPresent $file }
    foreach ($directory in @($directories.Keys | Sort-Object Length -Descending)) {
        if ($directory -ine $ProgramDir) { Remove-LmEmptyDirectory $directory }
    }
    Remove-LmFileIfPresent $manifest
    Remove-LmEmptyDirectory $ProgramDir
}

function Remove-Payload([string] $ProgramDir) {
    Invoke-LmMaintenance { Remove-LmInstalledPayload $ProgramDir } -AllowInterrupted
}

function Assert-LmColdCluster([string] $DataDir) {
    $pgData = Join-Path $DataDir postgres
    $version = Resolve-LmPath (Join-Path $pgData PG_VERSION)
    $control = Resolve-LmPath (Join-Path $pgData 'global\pg_control')
    if (-not [IO.File]::Exists($version) -or [IO.File]::ReadAllText($version).Trim() -ne '18' -or
        -not [IO.File]::Exists($control)) {
        throw 'No se encontró un clúster físico de PostgreSQL 18 en la carpeta postgres.'
    }
    if (Get-LmItem (Join-Path $pgData 'postmaster.pid') 'postmaster.pid') {
        throw 'El clúster conserva postmaster.pid. Se requiere un cierre limpio de PostgreSQL antes de continuar.'
    }
}

function Copy-LmFile([string] $From, [string] $To, [Collections.Generic.List[string]] $Created) {
    $source = [IO.File]::OpenRead($From)
    try {
        $destination = [IO.File]::Open($To, 'CreateNew', 'Write', 'None')
        try {
            if ($null -ne $Created) { $Created.Add($To) }
            $source.CopyTo($destination)
        } finally {
            $destination.Dispose()
        }
    } finally {
        $source.Dispose()
    }
}

function Get-LmDataInventory([string] $Root, [string] $CopyTo = '', [switch] $PathsOnly) {
    $files = [Collections.Generic.List[object]]::new()
    $directories = [Collections.Generic.List[string]]::new()
    $pending = [Collections.Generic.Stack[string]]::new()
    $pending.Push($Root)
    while ($pending.Count -gt 0) {
        $parent = $pending.Pop()
        foreach ($entry in [IO.Directory]::EnumerateFileSystemEntries($parent)) {
            $name = [IO.Path]::GetFileName($entry)
            Assert-LmComponent $name
            $item = Get-LmItem $entry $name
            if (-not $item) { throw "La carpeta cambió durante la lectura: $entry" }
            $relative = $entry.Substring($Root.Length + 1).Replace('\', '/')
            if ($item.PSIsContainer) {
                $directories.Add($relative)
                $pending.Push($entry)
                if ($CopyTo) { $null = [IO.Directory]::CreateDirectory((Get-LmChildPath $CopyTo $relative)) }
                continue
            }
            if ($PathsOnly) { continue }
            $digest = Get-LmSha256 $entry
            if ($CopyTo) { Copy-LmFile $entry (Get-LmChildPath $CopyTo $relative) }
            $files.Add([ordered]@{ path = $relative; sha256 = $digest })
        }
    }
    return [ordered]@{ version = 1; directories = $directories.ToArray(); files = $files.ToArray() }
}

function Assert-LmDataInventory($Expected, $Actual) {
    if ($Expected.version -ne 1 -or $Expected.directories -isnot [array] -or $Expected.files -isnot [array] -or
        $Expected.directories.Count -ne $Actual.directories.Count -or $Expected.files.Count -ne $Actual.files.Count) {
        throw 'El inventario del respaldo es incompatible o está incompleto.'
    }
    $directories = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    $files = [Collections.Generic.Dictionary[string, string]]::new([StringComparer]::Ordinal)
    foreach ($relative in $Actual.directories) { $null = $directories.Add($relative) }
    foreach ($file in $Actual.files) { $files.Add($file.path, $file.sha256) }
    foreach ($relative in $Expected.directories) {
        if ($relative -isnot [string] -or -not $directories.Remove($relative)) {
            throw "Carpeta alterada, inesperada o repetida en el respaldo: $relative"
        }
    }
    foreach ($file in $Expected.files) {
        if ($file.path -isnot [string] -or $file.sha256 -isnot [string] -or $file.sha256 -notmatch '\A[A-Fa-f0-9]{64}\z' -or
            -not $files.ContainsKey($file.path) -or $files[$file.path] -ne $file.sha256) {
            throw "Archivo alterado, inesperado o repetido en el respaldo: $($file.path)"
        }
        $null = $files.Remove($file.path)
    }
}

function Backup-Installation([string] $DataDir, [string] $BackupDir) {
    Invoke-LmMaintenance {
        $DataDir = Resolve-LmPath $DataDir -External
        $BackupDir = Resolve-LmPath $BackupDir -External
        Assert-LmDisjoint @($DataDir, $BackupDir)
        Assert-LmColdCluster $DataDir
        $existing = Get-LmItem $BackupDir
        if ($existing -and (-not $existing.PSIsContainer -or @(Get-ChildItem -LiteralPath $BackupDir -Force -ErrorAction Stop).Count)) {
            throw 'La carpeta de destino del respaldo debe estar vacía.'
        }
        $stage = New-LmStage $BackupDir
        try {
            $copy = Join-Path $stage datos
            $null = [IO.Directory]::CreateDirectory($copy)
            $expected = Get-LmDataInventory $DataDir $copy
            Assert-LmDataInventory $expected (Get-LmDataInventory $copy)
            Assert-LmColdCluster $DataDir
            Assert-LmColdCluster $copy
            $manifest = ConvertTo-Json -InputObject $expected -Depth 5
            [IO.File]::WriteAllText((Join-Path $stage 'inventario.json'), $manifest, [Text.UTF8Encoding]::new($false))
            if ($existing) {
                # Conservar la carpeta que eligió el usuario hasta que la copia esté verificada.
                $empty = $stage + '-destino'
                [IO.Directory]::Move($BackupDir, $empty)
                try {
                    [IO.Directory]::Move($stage, $BackupDir)
                } catch {
                    try { [IO.Directory]::Move($empty, $BackupDir) } catch {
                        throw "No se pudo devolver a su sitio la carpeta de respaldo original. Se conservó en $empty. $($_.Exception.Message)"
                    }
                    throw
                }
                try { [IO.Directory]::Delete($empty) } catch { Write-Warning "Revisá la carpeta anterior: $empty" }
            } else {
                [IO.Directory]::Move($stage, $BackupDir)
            }
        } finally {
            Remove-LmStage $stage
        }
    }
}

function Restore-Installation([string] $DataDir, [string] $BackupDir) {
    Invoke-LmMaintenance {
        $DataDir = Resolve-LmPath $DataDir -External
        $BackupDir = Resolve-LmPath $BackupDir -External
        Assert-LmDisjoint @($DataDir, $BackupDir)
        $source = Resolve-LmPath (Join-Path $BackupDir datos)
        $manifest = Resolve-LmPath (Join-Path $BackupDir 'inventario.json')
        if (@(Get-ChildItem -LiteralPath $BackupDir -Force -ErrorAction Stop).Count -ne 2) {
            throw 'El respaldo debe contener solo datos e inventario.json.'
        }
        Assert-LmColdCluster $source
        $expected = ConvertFrom-Json -InputObject (Read-LmUtf8 $manifest) -ErrorAction Stop
        $existing = Get-LmItem $DataDir
        if ($existing) {
            if (-not $existing.PSIsContainer) { throw 'El destino de restauración debe ser una carpeta.' }
            if (@(Get-ChildItem -LiteralPath $DataDir -Force -ErrorAction Stop).Count) {
                Assert-LmColdCluster $DataDir
                # Verificar los tipos de todas las rutas que se van a conservar.
                $null = Get-LmDataInventory $DataDir -PathsOnly
            }
        }

        $stage = New-LmStage $DataDir $existing
        try {
            Assert-LmDataInventory $expected (Get-LmDataInventory $source $stage)
            Assert-LmDataInventory $expected (Get-LmDataInventory $stage)
            Assert-LmColdCluster $stage
            # Las autorizaciones de escritorio y solicitudes son temporales, no datos restaurables.
            $temporaryAccess = Join-Path $stage 'configuracion-local'
            if ([IO.Directory]::Exists($temporaryAccess)) { [IO.Directory]::Delete($temporaryAccess,$true) }
            # Un respaldo no debe volver a enviar trabajos históricos. El supervisor
            # conservará los registros y renovará la identidad de impresión al arrancar.
            $marcaRestauracion = [guid]::NewGuid().ToString()
            [IO.File]::WriteAllText((Join-Path $stage "impresion-restaurada"), $marcaRestauracion)
            [IO.File]::WriteAllText((Join-Path $stage "pagos-restaurados"), $marcaRestauracion)
            if ($existing) {
                $original = $stage + '-anterior'
                [IO.Directory]::Move($DataDir, $original)
                try {
                    [IO.Directory]::Move($stage, $DataDir)
                } catch {
                    try { [IO.Directory]::Move($original, $DataDir) } catch {
                        throw "No se pudo volver a poner el directorio original en su sitio. Se conservó en $original. $($_.Exception.Message)"
                    }
                    throw
                }
                return $original
            }
            [IO.Directory]::Move($stage, $DataDir)
        } finally {
            Remove-LmStage $stage
        }
    }
}
