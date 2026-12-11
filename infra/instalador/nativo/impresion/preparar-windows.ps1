function Prepare-LocalPrinters {
    # Se ejecuta sólo desde el asistente elevado, nunca desde una petición web.
    $choices = @('Consultar impresoras y controladores', 'Agregar impresora IPP de la red local',
        'Abrir la instalación de impresoras de Windows', 'Consultar compatibilidad y complementos')
    $selection = (Show-Page 'Preparar impresoras' 'Windows conserva sus controladores y colas compartidos. No se cambia la impresora predeterminada ni se imprime una prueba automáticamente.' @(
        @{Key='op';Label='Operación';Type='choice';Values=$choices})).op
    if ($selection -eq $choices[0]) {
        $printers = @(Get-Printer -ErrorAction Stop | Select-Object Name,DriverName,PortName,PrinterStatus)
        $drivers = @(Get-PrinterDriver -ErrorAction Stop | Select-Object Name,Manufacturer,MajorVersion)
        # El asistente no tiene consola: Format-Table puede envolver columnas a un carácter.
        $printerLines = foreach ($printer in $printers) {
            "$($printer.Name)`r`nControlador: $($printer.DriverName)`r`nPuerto: $($printer.PortName)`r`nEstado: $($printer.PrinterStatus)`r`n"
        }
        $driverLines = foreach ($driver in $drivers) { "$($driver.Name) · $($driver.Manufacturer) (versión $($driver.MajorVersion))" }
        $text = "Impresoras instaladas:`r`n" + ($printerLines -join "`r`n") + "`r`nControladores disponibles:`r`n" + ($driverLines -join "`r`n")
        Message $text
        return
    }
    if ($selection -eq $choices[1]) {
        $v = Show-Page 'Agregar impresora IPP' 'Usá una impresora de la red local compatible con IPP/Mopria. Para USB, conectala y usá el asistente de Windows. Una cola existente se conserva.' @(
            @{Key='nombre';Label='Nombre de la cola'}, @{Key='direccion';Label='Dirección http(s) IPP con IP local, por ejemplo http://192.168.1.50/ipp/print'})
        if (!$v.nombre -or $v.nombre.Length -gt 128 -or $v.nombre -match '[\x00-\x1f]') { throw 'Nombre de cola inválido.' }
        $uri = [Uri]$v.direccion
        $ip = $null
        if (!$uri.IsAbsoluteUri -or $uri.Scheme -notin @('http','https') -or $uri.UserInfo -or
            ![Net.IPAddress]::TryParse($uri.Host,[ref]$ip)) { throw 'Indicá una dirección IPP http(s) con la IP de la red local, sin credenciales.' }
        $b = $ip.GetAddressBytes()
        if ($b.Length -ne 4 -or !($b[0] -eq 10 -or ($b[0] -eq 172 -and $b[1] -ge 16 -and $b[1] -le 31) -or ($b[0] -eq 192 -and $b[1] -eq 168))) {
            throw 'La impresora debe estar en una red IPv4 privada.'
        }
        if (Get-Printer -Name $v.nombre -ErrorAction SilentlyContinue) { throw 'Esa cola ya existe. Vinculala en La Montaña; no se reemplazó.' }
        if (@(Get-Printer | ForEach-Object { Get-PrintJob -PrinterName $_.Name -ErrorAction Stop }).Count) { throw 'Esperá a que terminen los trabajos antes de preparar otra impresora.' }
        Add-Printer -Name $v.nombre -IppURL $uri.AbsoluteUri -ErrorAction Stop
        Message 'Cola preparada por Windows. Revisá su controlador y vinculala con la impresora de su sucursal en La Montaña. No se imprimió una prueba.'
        return
    }
    if ($selection -eq $choices[2]) {
        if (@(Get-Printer -ErrorAction Stop | ForEach-Object { Get-PrintJob -PrinterName $_.Name -ErrorAction Stop }).Count) { throw 'Esperá a que terminen los trabajos antes de abrir la instalación de impresoras.' }
        # El asistente nativo aplica políticas, firmas y aceptación de licencias del proveedor.
        Start-Process "$env:SystemRoot\System32\rundll32.exe" -ArgumentList 'printui.dll,PrintUIEntry /il' -Wait
        Message 'Volvé a consultar las colas y asociá el equipo desde Impresoras y papel. Si Windows solicita un controlador, usá el paquete oficial de su fabricante.'
        return
    }
    Message ('IPP/Mopria usa el controlador de clase incluido en Windows 11. Los modelos USB antiguos pueden necesitar el controlador firmado del fabricante. ' +
        'Los controladores PCL/PostScript disponibles se usan únicamente con modelos que admitan ese lenguaje. ' +
        'Windows Protected Print se respeta: La Montaña no lo desactiva. ' +
        'Un controlador instalado no certifica que el dispositivo haya terminado físicamente. Consultá docs de impresión local y el catálogo incluido en el programa.')
}
