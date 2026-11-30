Unicode true
ManifestDPIAware true
RequestExecutionLevel admin
!include "LogicLib.nsh"
!include "x64.nsh"
Name "La Montaña · Instalación para imprentas"
OutFile "${SALIDA}"
Icon "montana.ico"
SetCompressor zlib
SetCompress off
ShowInstDetails show
AutoCloseWindow true
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "La Montaña"
VIAddVersionKey "CompanyName" "YG Soluciones"
VIAddVersionKey "FileDescription" "Instalación comercial para Windows 11 x64"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "LegalCopyright" "Alejandro Herms y Agustín Tejero"
Caption "Instalación de La Montaña"
LoadLanguageFile "${NSISDIR}/Contrib/Language files/Spanish.nlf"
Page instfiles
Function .onInit
  IfSilent 0 +3
  SetErrorLevel 2
  Quit
  ${IfNot} ${RunningX64}
    MessageBox MB_ICONSTOP "Este instalador requiere Windows 11 x64."
    Abort
  ${EndIf}
  SetRegView 64
  ReadRegStr $0 HKLM "SOFTWARE\Microsoft\Windows NT\CurrentVersion" "CurrentBuildNumber"
  ${If} $0 < 22000
    MessageBox MB_ICONSTOP "Este instalador requiere Windows 11 x64."
    Abort
  ${EndIf}
FunctionEnd
Section
  InitPluginsDir
  SetOutPath "$PLUGINSDIR"
  File /oname=EULA.txt "${RECURSOS}/EULA.txt"
  File /oname=AVISOS-TERCEROS.txt "${RECURSOS}/AVISOS-TERCEROS.txt"
  File /oname=interfaz.ps1 "${RECURSOS}/interfaz.ps1"
  File /oname=operaciones.ps1 "${RECURSOS}/operaciones.ps1"
  File /oname=gestionar.ps1 "${RECURSOS}/gestionar.ps1"
  File /oname=mantenimiento.ps1 "${RECURSOS}/mantenimiento.ps1"
  File /oname=inventario.sha256 "${INVENTARIO}"
  File /oname=contenido.zip "${CONTENIDO}"
  DetailPrint "Abriendo el asistente comercial…"
  StrCpy $1 "$WINDIR\Sysnative\WindowsPowerShell\v1.0\powershell.exe"
  ExecWait '"$1" -NoLogo -NoProfile -STA -ExecutionPolicy RemoteSigned -WindowStyle Hidden -File "$PLUGINSDIR\gestionar.ps1" -Version "${VERSION}" -Huella "${HUELLA_EULA}"' $0
  IfErrors fallo
  SetErrorLevel $0
  Quit
  fallo:
  MessageBox MB_ICONSTOP "Windows no pudo abrir el asistente."
  SetErrorLevel 1
SectionEnd
