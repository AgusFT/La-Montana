param([Parameter(Mandatory)][string]$Dependencias,[Parameter(Mandatory)][string]$Salida)
$ErrorActionPreference = 'Stop'
& python "$PSScriptRoot\nativo\crear.py" $Dependencias $Salida
exit $LASTEXITCODE
