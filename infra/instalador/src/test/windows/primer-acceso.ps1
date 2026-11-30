param([string]$Nativo=(Join-Path $PSScriptRoot '..\..\..\nativo'))
$ErrorActionPreference='Stop'
. "$Nativo\mantenimiento.ps1"
. "$Nativo\operaciones.ps1"
. "$Nativo\primer-acceso.ps1"

# Probar los límites de la operación de alta y el almacenamiento real con DPAPI.
# El instalador completo comprueba el acceso HTTP y la entrega entre usuarios.
class RechazoAlta : Exception {
    [object]$Response = @{StatusCode=400}
}
function Assert-Receipt($ok,$message) { if (!$ok) { throw $message } }
function Get-DesktopOwnerSid { return $script:sidPrueba }
function Private-Directory($Path) { [void][IO.Directory]::CreateDirectory($Path) }
function Read-Owner {
    $script:lecturas++
    if ($script:cancelar) { throw [OperationCanceledException]::new() }
    return @{nombre='Nombre';apellido='Apellido';correo='PrEUba@example.invalid';contrasena=$script:clave}
}
function Local-Api($Config,$Path,$Body) {
    if ($Path -eq 'estado') { return @{cuentasCompletas=$script:alta;soporteExiste=$script:alta} }
    Assert-Receipt ($Body.propietario.contrasena -ceq $script:clave) 'Cambió la clave enviada al alta.'
    switch ($script:respuesta) {
        'rechazo' { throw [RechazoAlta]::new() }
        'interrumpir' { throw [TimeoutException]::new() }
        'confirmar' { $script:alta=$true }
        'perder' { $script:alta=$true; throw [TimeoutException]::new() }
    }
}
function Message($Text) { $script:cancelar=$true }
function Get-ConfirmedReceiptEmail($Config,$Receipt) {
    if ($Receipt.contrasena -ceq $script:clave) { return 'preuba@example.invalid' }
}

$root=Join-Path ([IO.Path]::GetTempPath()) ('lm-primer-acceso-'+[guid]::NewGuid())
$cfg=@{id=[guid]::NewGuid().ToString();bind='127.0.0.1';webPuerto=18420}
$script:clave=' Á!%&'+[guid]::NewGuid().ToString('N')+' # '
$script:sidPrueba=[Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$pending=Join-Path $root ('primer-acceso\'+$cfg.id+'.pendiente')
$ready=Join-Path $root ('primer-acceso\'+$cfg.id+'.entrega')
try {
    $script:alta=$true
    $script:lecturas=0
    Assert-Receipt (!(Confirm-Owner $cfg 'Desarrollo' $root)) 'Una reparación generó un comprobante.'
    Assert-Receipt ($lecturas -eq 0) 'Una cuenta existente volvió a pedir la clave.'
    $script:alta=$false
    foreach($scenario in 'cancelar','rechazo') {
        $script:cancelar=$scenario -eq 'cancelar'; $script:respuesta='rechazo'
        try { Confirm-Owner $cfg 'Desarrollo' $root; throw 'Se esperaba cancelación.' }
        catch [OperationCanceledException] {}
        Assert-Receipt (!(Test-Path $pending) -and !(Test-Path $ready)) 'Quedaron datos de un alta cancelada o rechazada.'
    }
    $script:cancelar=$false; $script:respuesta='interrumpir'
    try { Confirm-Owner $cfg 'Desarrollo' $root; throw 'Se esperaba el aviso para retomar.' }
    catch { if ($_.Exception.Message -notlike 'No se pudo confirmar el alta.*') { throw } }
    Assert-Receipt ((Test-Path $pending) -and !(Test-Path $ready)) 'Se perdió el alta pendiente.'
    $sidOriginal=$script:sidPrueba
    $script:sidPrueba='S-1-5-18'
    try { Confirm-Owner $cfg 'Desarrollo' $root; throw 'Otro usuario retomó el alta.' }
    catch { if ($_.Exception.Message -notlike 'Retomá el alta desde el usuario*') { throw } }
    $script:sidPrueba=$sidOriginal
    $script:respuesta='perder'; $before=$lecturas
    Assert-Receipt ((Confirm-Owner $cfg 'Desarrollo' $root) -eq $cfg.id) 'No se recuperó el alta confirmada con respuesta perdida.'
    Assert-Receipt ($lecturas -eq $before -and !(Test-Path $pending)) 'Se pidió de nuevo la contraseña o quedó un pendiente.'
    $receipt=Read-ReceiptEnvelope $ready
    Assert-Receipt ($receipt.correo -ceq 'preuba@example.invalid' -and $receipt.contrasena -ceq $clave -and $receipt.id -eq $cfg.id) 'Datos incorrectos en la entrega.'
    $ciphertext=[Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($ready))
    Assert-Receipt (!$ciphertext.Contains($clave) -and !$ciphertext.Contains($receipt.correo)) 'El contenido provisional expone datos del propietario.'
    Assert-Receipt ((Confirm-Owner $cfg 'Desarrollo' $root) -eq $cfg.id) 'No se puede reintentar la entrega.'
    $script:sidPrueba='S-1-5-18'
    Assert-Receipt (!(Confirm-Owner $cfg 'Desarrollo' $root)) 'Otro usuario obtuvo el comprobante.'
    $InstalacionEntrega=[guid]$cfg.id
    Assert-Receipt ((Get-ReceiptFolder 'Standard' $InstalacionEntrega) -ne (Get-ReceiptFolder 'Desarrollo' $InstalacionEntrega)) 'Los perfiles comparten el destino del archivo.'
    $PerfilEntrega='Standard'
    try { Publish-PersonalReceipt $receipt; throw 'El perfil equivocado recibió la entrega.' }
    catch { if ($_.Exception.Message -notlike 'El comprobante pertenece a otra instalación*') { throw } }
    $PerfilEntrega='Desarrollo'
    function Get-ReceiptFolder($Profile,[guid]$Id) { return (Join-Path $root "$Profile-$Id") }
    $personal=Publish-PersonalReceipt $receipt
    $bytes=[IO.File]::ReadAllBytes($personal)
    Assert-Receipt ($bytes[0] -eq 239 -and $bytes[1] -eq 187 -and $bytes[2] -eq 191) 'Falta la marca UTF-8.'
    Assert-Receipt (([IO.File]::ReadAllLines($personal) -ccontains ('Contraseña inicial        '+$clave))) 'La clave del archivo difiere del alta.'
    Assert-Receipt ((Get-Item $personal).IsReadOnly) 'El archivo se puede editar por accidente.'
    Assert-Receipt ((Publish-PersonalReceipt $receipt) -eq $personal) 'El reintento no encontró la misma copia.'
    [IO.File]::SetAttributes($personal,'Normal')
    [IO.File]::WriteAllText($personal,'Archivo personal preexistente')
    try { Publish-PersonalReceipt $receipt; throw 'Se esperaba un conflicto de archivo.' }
    catch { if ($_.Exception.Message -notlike 'Ya existe otro archivo*') { throw } }
    Assert-Receipt ((Test-Path $ready) -and ([IO.File]::ReadAllText($personal) -ceq 'Archivo personal preexistente')) 'La entrega fallida perdió el pendiente o sobrescribió un archivo.'
    [IO.File]::Delete($personal)
    $null=Publish-PersonalReceipt $receipt
    [IO.File]::SetAttributes($personal,'Normal')
    Remove-Item -LiteralPath $ready
    Assert-Receipt (!(Confirm-Owner $cfg 'Desarrollo' $root)) 'La reparación recreó la clave de una cuenta existente.'
    Write-Output 'Primer acceso verificado.'
} finally { if ([IO.Directory]::Exists($root)) { [IO.Directory]::Delete($root,$true) } }
