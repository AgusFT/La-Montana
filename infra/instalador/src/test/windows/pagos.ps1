# Ejecutar en una consola elevada de Windows PowerShell 5.1, con el servicio del perfil instalado.
param([string]$Programa = "$PSScriptRoot\..\..\..\nativo", [string]$Servicio = 'LaMontana-Standard',
      [Parameter(Mandatory=$true)][string]$Respaldo)
$ErrorActionPreference = 'Stop'
. (Join-Path $Programa 'mantenimiento.ps1')
. (Join-Path $Programa 'operaciones.ps1')
$root = Join-Path ([Environment]::GetFolderPath('CommonApplicationData')) ('lm-pagos-' + [guid]::NewGuid().ToString('N'))
Private-Directory $root
try {
    $keys = Join-Path $root 'claves'
    Protect-PaymentKey $keys $Servicio
    $key = Join-Path $keys 'maestra'
    $hash = Get-LmSha256 $key
    Protect-PaymentKey $keys $Servicio
    if ((Get-LmSha256 $key) -ne $hash -or (Get-Item $key).Length -ne 32) { throw 'La reparación cambió la clave.' }
    $sid = ([Security.Principal.NTAccount]::new("NT SERVICE\$Servicio")).Translate([Security.Principal.SecurityIdentifier]).Value
    foreach ($path in @($keys,$key)) {
        $acl = Get-Acl -LiteralPath $path
        $rules = @($acl.GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier]))
        if (!$acl.AreAccessRulesProtected -or $rules.Count -ne 3) { throw 'ACL de pagos inesperada.' }
        foreach ($rule in $rules) {
            if ($rule.IdentityReference.Value -notin @('S-1-5-18','S-1-5-32-544',$sid)) { throw 'Principal ajeno en la clave.' }
            if ($rule.IdentityReference.Value -eq $sid -and ($rule.FileSystemRights -band [Security.AccessControl.FileSystemRights]::WriteData)) { throw 'El servicio tiene escritura sobre la clave.' }
        }
    }
    $corrupta = Join-Path $root 'clave-truncada'
    [IO.File]::WriteAllBytes($corrupta, [byte[]](1,2,3))
    $rechazado=$false
    try { Assert-PaymentKey $corrupta } catch { $rechazado=$true }
    if (!$rechazado) { throw 'Se aceptó una clave truncada.' }
    $original = Read-Properties (Join-Path $Respaldo 'datos\instalacion.properties')
    $nueva = @{respaldo=$Respaldo;modo=$original.modo;token=(New-Secret);id=[guid]::NewGuid().ToString();dbPassword=(New-Secret)}
    $data = Join-Path $root 'datos'
    Restore-NewProfileData $data $nueva
    if ($nueva.id -cne $original.id -or $nueva.dbPassword -cne $original.dbPassword -or $nueva.token -ceq $original.token) { throw 'La identidad o las credenciales de recuperación son incorrectas.' }
    if (!(Test-Path (Join-Path $data 'postgres\global\pg_control')) -or !(Test-Path (Join-Path $data 'impresion-restaurada'))) { throw 'La base o la marca de restauración no se recuperaron.' }
    if (!(Test-Path -LiteralPath (Join-Path $data 'pagos-restaurados'))) { throw 'Falta la marca de recuperación de pagos.' }
    $restoredConfig = Read-Properties (Join-Path $data 'instalacion.properties')
    $restoredConfig.origenProxy='https://imprenta-restaurada.example.org'
    Write-Properties (Join-Path $data 'instalacion.properties') $restoredConfig
    function Register-Menu($Profile,$Program,$Url,$Version) { $script:urlRegistrada = $Url }
    Register-RestoredMenu 'Standard' $Programa $data '0.4.9'
    if ($script:urlRegistrada -ne 'https://imprenta-restaurada.example.org/') { throw 'El acceso no recuperó la URL del respaldo.' }
    $rechazado=$false
    try { Restore-NewProfileData $data $nueva } catch { $rechazado=$true }
    if (!$rechazado) { throw 'La recuperación aceptó un destino ya ocupado.' }
    [IO.File]::WriteAllBytes((Join-Path $root 'interfaz.ps1'),[IO.File]::ReadAllBytes((Join-Path $Programa 'interfaz.ps1')))
    . (Join-Path $root 'interfaz.ps1')
    $script:WizardHost=1
    $entrada=Get-Entry @{origenProxy='https://imprenta.example.org';bind='127.0.0.1';webPuerto='18320'}
    Complete-Wizard 0 $entrada
    if (![IO.File]::ReadAllText((Join-Path $root 'resultado.ini'),[Text.Encoding]::Unicode).Contains("url=$entrada")) { throw 'El asistente perdió el origen público.' }
    Write-Output 'Clave conservada, permisos de Windows y recuperación en perfil vacío verificados.'
} finally {
    if ([IO.Directory]::Exists($root)) { [IO.Directory]::Delete($root,$true) }
}
