Target amd64-unicode
Unicode true
!include MUI2.nsh
!include LogicLib.nsh
!include Sections.nsh
!include nsDialogs.nsh
!include FileFunc.nsh
!include TextFunc.nsh
Name "La Montaña Demo"
BrandingText "YG Soluciones"
ManifestDPIAware true
OutFile "${SALIDA}"
RequestExecutionLevel user
!define RAIZ "$LOCALAPPDATA\Programs\YG Soluciones\LaMontanaDemoNativa"
!define DATOS "$LOCALAPPDATA\YG-Soluciones\LaMontanaDemo\nativa"
!define REGKEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\LaMontanaDemoNativa"
!define AVISO "Se eliminarán los pedidos, adjuntos, tutoriales, correos de prueba y la base de datos de esta demo. Esta operación es permanente."
InstallDir "${RAIZ}"
SetCompressor zlib
Var Instalada
Var VersionAnterior
Var Inventario
Var Operacion
Var SoloDatos
Var RadioRetirar
Var Preferencia
Var PreferenciaGuardada
Var Destino
!define MUI_WELCOMEFINISHPAGE_BITMAP "lateral.bmp"
!define MUI_UNWELCOMEFINISHPAGE_BITMAP "lateral.bmp"
!define MUI_ICON "montana.ico"
!define MUI_UNICON "montana.ico"
!define MUI_WELCOMEPAGE_TITLE "La Montaña Demo en tu PC"
!define MUI_WELCOMEPAGE_TEXT "La demo abre en tu navegador. Java y Node.js ejecutan la aplicación en tu PC, PostgreSQL guarda tus pedidos, ClamAV revisa los adjuntos y Mailpit recibe los correos de prueba.$\r$\n$\r$\nSe instala para tu usuario de Windows. Podrás elegir la carpeta del programa y si querés un acceso en el escritorio."
!define MUI_PAGE_CUSTOMFUNCTION_PRE SoloNueva
!insertmacro MUI_PAGE_WELCOME
Page custom Mantenimiento Elegir
!define MUI_PAGE_CUSTOMFUNCTION_PRE Directorio
!define MUI_DIRECTORYPAGE_TEXT_TOP "Elegí la carpeta del programa. La base de datos y tus archivos se guardan por separado en el perfil de Windows."
!insertmacro MUI_PAGE_DIRECTORY
!define MUI_PAGE_CUSTOMFUNCTION_PRE SoloNueva
!define MUI_COMPONENTSPAGE_TEXT_TOP "El acceso del menú Inicio abre la demo. También podés agregar un acceso en el escritorio."
!insertmacro MUI_PAGE_COMPONENTS
Page custom ConfirmarRetiro
!define MUI_PAGE_CUSTOMFUNCTION_SHOW Progreso
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_TITLE "Instalación completada"
!define MUI_FINISHPAGE_TEXT "Ya podés abrir La Montaña Demo desde el menú Inicio."
!define MUI_FINISHPAGE_RUN
!define MUI_FINISHPAGE_RUN_FUNCTION Abrir
!define MUI_FINISHPAGE_RUN_TEXT "Abrir La Montaña Demo"
!define MUI_PAGE_CUSTOMFUNCTION_SHOW Final
!insertmacro MUI_PAGE_FINISH
UninstPage custom un.ConfirmarRetiro
!insertmacro MUI_UNPAGE_INSTFILES
!define MUI_FINISHPAGE_TITLE "Desinstalación completada"
!define MUI_FINISHPAGE_TEXT "Se retiraron la aplicación y sus datos de este usuario."
!insertmacro MUI_UNPAGE_FINISH
!insertmacro MUI_LANGUAGE "Spanish"
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=1034 "ProductName" "La Montaña Demo"
VIAddVersionKey /LANG=1034 "CompanyName" "YG Soluciones"
VIAddVersionKey /LANG=1034 "FileDescription" "Instalador de La Montaña Demo para Windows x64"
VIAddVersionKey /LANG=1034 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1034 "LegalCopyright" "YG Soluciones"

!macro Fallo texto
  SetErrorLevel 1
  DetailPrint "${texto}"
  MessageBox MB_OK|MB_ICONSTOP "${texto}" /SD IDOK
  Abort
!macroend
!macro Exclusivo
  System::Call 'kernel32::CreateMutexW(p 0, i 0, w "Global\LaMontanaDemoNativaMantenimiento") p.r0 ?e'
  Pop $1
  ${If} $0 == 0
  ${OrIf} $1 == 183
    !insertmacro Fallo "Hay otra operación de mantenimiento en curso. Esperá a que termine."
  ${EndIf}
  System::Call 'kernel32::CreateMutexW(p 0, i 0, w "Local\LaMontanaDemoNativaInstalacion") p.r0 ?e'
  Pop $1
  ${If} $0 == 0
  ${OrIf} $1 == 183
    !insertmacro Fallo "Ya hay otra operación de instalación en curso."
  ${EndIf}
!macroend

Function SoloNueva
  ${If} $Instalada != ""
  ${OrIf} $SoloDatos == 1
    Abort
  ${EndIf}
FunctionEnd
Function Directorio
  ${If} $Instalada != ""
  ${OrIf} $Operacion == "retirar"
    Abort
  ${EndIf}
FunctionEnd
Function Mantenimiento
  ${If} $Instalada == ""
  ${AndIf} $SoloDatos != 1
    Abort
  ${EndIf}
  !insertmacro MUI_HEADER_TEXT "Mantenimiento de la demo" "Elegí qué querés hacer en este equipo."
  nsDialogs::Create 1018
  Pop $0
  ${If} $SoloDatos == 1
    StrCpy $1 "Encontramos datos de una instalación anterior."
    StrCpy $2 "${DATOS}"
    StrCpy $3 "Instalar ${VERSION} y recuperar mis datos"
  ${Else}
    StrCpy $1 "La Montaña Demo $VersionAnterior está instalada en esta carpeta"
    StrCpy $2 "$Instalada"
    StrCpy $3 "Reparar la demo"
    ${If} $VersionAnterior != "${VERSION}"
      StrCpy $3 "Reparar y actualizar a ${VERSION}"
    ${EndIf}
  ${EndIf}
  ${NSD_CreateLabel} 0 0 100% 12u "$1"
  Pop $0
  ${NSD_CreateText} 0 14u 100% 15u "$2"
  Pop $0
  SendMessage $0 ${EM_SETREADONLY} 1 0
  ${NSD_CreateRadioButton} 0 42u 100% 14u "$3"
  Pop $1
  ${NSD_CreateLabel} 12u 58u -12u 18u "Conserva tus pedidos, archivos y fecha de vencimiento."
  Pop $0
  ${NSD_CreateRadioButton} 0 86u 100% 14u "Desinstalar la demo"
  Pop $RadioRetirar
  ${NSD_CreateLabel} 12u 102u -12u 24u "Elimina la demo y sus datos. Podrás revisar la decisión antes de continuar."
  Pop $0
  ${If} $Operacion == "retirar"
    ${NSD_Check} $RadioRetirar
    ${NSD_SetFocus} $RadioRetirar
  ${Else}
    ${NSD_Check} $1
    ${NSD_SetFocus} $1
  ${EndIf}
  nsDialogs::Show
FunctionEnd
Function Elegir
  ${NSD_GetState} $RadioRetirar $0
  StrCpy $Operacion "instalar"
  ${If} $0 == ${BST_CHECKED}
    StrCpy $Operacion "retirar"
  ${EndIf}
FunctionEnd
!macro ConfirmacionRetiro
  !insertmacro MUI_HEADER_TEXT "Desinstalar La Montaña Demo" "Revisá qué se va a eliminar antes de continuar."
  nsDialogs::Create 1018
  Pop $0
  ${NSD_CreateLabel} 0 0 100% 29u "${AVISO}"
  Pop $0
  ${NSD_CreateLabel} 0 33u 100% 26u "Si es la última demo que usa la vigencia de este equipo, se borrará su fecha de inicio."
  Pop $0
  StrCpy $1 "$INSTDIR"
  ${If} $SoloDatos == 1
    StrCpy $1 "${DATOS}"
  ${EndIf}
  ${NSD_CreateLabel} 0 67u 100% 12u "Ubicación de la demo"
  Pop $0
  ${NSD_CreateText} 0 81u 100% 15u "$1"
  Pop $0
  SendMessage $0 ${EM_SETREADONLY} 1 0
  ${NSD_CreateLabel} 0 109u 100% 21u "Para conservar la demo y sus datos, elegí Cancelar."
  Pop $0
  GetDlgItem $0 $HWNDPARENT 1
  ${NSD_SetText} $0 "Desinstalar"
  GetDlgItem $0 $HWNDPARENT 2
  ${NSD_SetFocus} $0
  nsDialogs::Show
!macroend
Function ConfirmarRetiro
  ${If} $Operacion != "retirar"
    Abort
  ${EndIf}
  !insertmacro ConfirmacionRetiro
FunctionEnd
Function un.ConfirmarRetiro
  !insertmacro ConfirmacionRetiro
FunctionEnd
Function Progreso
  ${If} $Operacion == "retirar"
    !insertmacro MUI_HEADER_TEXT "Desinstalando la demo" "Cerrando los servicios y retirando los archivos de la demo."
  ${ElseIf} $Instalada != ""
    !insertmacro MUI_HEADER_TEXT "Reparando la demo" "Preparando y comprobando los componentes del programa."
  ${EndIf}
FunctionEnd
Function Final
  ${If} $Operacion == "retirar"
    ${NSD_Uncheck} $mui.FinishPage.Run
    ShowWindow $mui.FinishPage.Run ${SW_HIDE}
    ${NSD_SetText} $mui.FinishPage.Title "Desinstalación completada"
    ${NSD_SetText} $mui.FinishPage.Text "Se retiraron la aplicación y sus datos de este usuario."
  ${ElseIf} $Instalada != ""
    ${NSD_SetText} $mui.FinishPage.Title "Reparación completada"
    ${NSD_SetText} $mui.FinishPage.Text "Ya podés abrir la demo. Tus pedidos, archivos y fecha de vencimiento se conservaron."
  ${EndIf}
FunctionEnd
Function Abrir
  ${If} $Operacion != "retirar"
    ExecShell "open" "$INSTDIR\app\java\bin\javaw.exe" '-jar "$INSTDIR\app\panel.jar"'
  ${EndIf}
FunctionEnd

!macro Gestionar
  File archivos.mjs
  File mantenimiento.ps1
  ${If} $Operacion == "retirar"
    DetailPrint "Cerrando la demo y retirando sus componentes y datos…"
  ${Else}
    DetailPrint "Comprobando y preparando los componentes del programa…"
  ${EndIf}
  nsExec::ExecToStack /OEM '"$SYSDIR\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "$PLUGINSDIR\mantenimiento.ps1" "$Operacion" "$Destino" "$Inventario" "$PLUGINSDIR\contenido.zip" ${TAMANO_BYTES} $Preferencia'
  Pop $0
  Pop $1
  ${If} $0 != 0
    ${If} ${FileExists} "$PLUGINSDIR\error.txt"
      FileOpen $2 "$PLUGINSDIR\error.txt" r
      FileReadUTF16LE $2 $1
      FileClose $2
    ${EndIf}
    !insertmacro Fallo "No se pudo completar la operación.$\r$\n$1"
  ${EndIf}
!macroend
!macro FinalizarRetiro
  ${If} $Destino != "ninguno"
    ClearErrors
    Delete "$INSTDIR\Desinstalar.exe"
    ${If} ${FileExists} "$INSTDIR\Desinstalar.exe"
      !insertmacro Fallo "Cerrá el archivo Desinstalar.exe y volvé a intentar."
    ${EndIf}
    RMDir "$INSTDIR"
    ${If} $INSTDIR == "${RAIZ}"
      RMDir "$LOCALAPPDATA\Programs\YG Soluciones"
    ${EndIf}
  ${EndIf}
  DeleteRegKey HKCU "${REGKEY}"
  System::Call 'advapi32::RegOpenKeyExW(p -2147483647, w "${REGKEY}", i 0, i 0x20019, *p .r1) i.r0'
  ${If} $0 == 0
    System::Call 'advapi32::RegCloseKey(p r1)'
  ${EndIf}
  ${If} $0 != 2
  ${AndIf} $0 != 3
    !insertmacro Fallo "Windows no pudo verificar el retiro del registro de la demo. Volvé a intentar."
  ${EndIf}
!macroend

Section "Aplicación y servicios" Programa
  SectionIn RO
  AddSize ${TAMANO_KIB}
  InitPluginsDir
  SetOutPath "$PLUGINSDIR"
  File /oname=actual.gz "${INVENTARIO}"
  File archivos-0.1.*.sha256.gz
  File /oname=node.exe "${NODO}"
  StrCpy $Destino "$INSTDIR"
  ${If} $Operacion == "instalar"
    SetCompress off
    File /oname=contenido.zip "${CONTENIDO}"
    SetCompress auto
  ${ElseIf} $SoloDatos == 1
    StrCpy $Destino "ninguno"
  ${EndIf}
  !insertmacro Gestionar
  ${If} $Operacion == "retirar"
    !insertmacro FinalizarRetiro
  ${Else}
    ClearErrors
    WriteUninstaller "$INSTDIR\Desinstalar.exe"
    WriteRegStr HKCU "${REGKEY}" "DisplayName" "La Montaña Demo (Windows nativa)"
    WriteRegStr HKCU "${REGKEY}" "DisplayVersion" "${VERSION}"
    WriteRegStr HKCU "${REGKEY}" "Publisher" "YG Soluciones"
    WriteRegStr HKCU "${REGKEY}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKCU "${REGKEY}" "DisplayIcon" "$INSTDIR\app\montana.ico"
    WriteRegStr HKCU "${REGKEY}" "UninstallString" '"$INSTDIR\Desinstalar.exe"'
    ${If} ${Errors}
      !insertmacro Fallo "Windows no pudo completar el registro de la demo. Volvé a ejecutar el instalador."
    ${EndIf}
  ${EndIf}
SectionEnd
Section "Acceso en escritorio" Escritorio
SectionEnd
!insertmacro MUI_FUNCTION_DESCRIPTION_BEGIN
 !insertmacro MUI_DESCRIPTION_TEXT ${Programa} "Incluye el programa, PostgreSQL, el antivirus y el buzón de prueba."
 !insertmacro MUI_DESCRIPTION_TEXT ${Escritorio} "Permite abrir la demo desde el escritorio."
!insertmacro MUI_FUNCTION_DESCRIPTION_END
Function .onSelChange
  StrCpy $Preferencia 0
  ${If} ${SectionIsSelected} ${Escritorio}
    StrCpy $Preferencia 1
  ${EndIf}
FunctionEnd

Function .onInit
  !insertmacro Exclusivo
  SetShellVarContext current
  InitPluginsDir
  StrCpy $Inventario "ninguno"
  StrCpy $Operacion "instalar"
  StrCpy $Preferencia 1
  ReadRegStr $0 HKCU "${REGKEY}" "UninstallString"
  ReadRegStr $Instalada HKCU "${REGKEY}" "InstallLocation"
  ReadRegStr $VersionAnterior HKCU "${REGKEY}" "DisplayVersion"
  ${If} $Instalada == ""
    ${If} $0 != ""
      StrCpy $2 $0 "" 1
      StrCpy $2 $2 -1
      ${GetParent} "$2" $Instalada
      ${If} $Instalada == ""
      ${OrIf} $0 != '"$Instalada\Desinstalar.exe"'
        !insertmacro Fallo "Windows tiene un registro incompleto de la demo. Revisá su ubicación antes de continuar."
      ${EndIf}
    ${ElseIf} ${FileExists} "${DATOS}\.yg-demo-programa"
      FileOpen $1 "${DATOS}\.yg-demo-programa" r
      FileReadUTF16LE $1 $2
      ${TrimNewLines} $2 $Instalada
      FileReadUTF16LE $1 $PreferenciaGuardada
      FileClose $1
      ${IfNot} ${FileExists} "$Instalada\app\version.txt"
        ${If} ${FileExists} "$Instalada\app\*.*"
          !insertmacro Fallo "La carpeta guardada para la demo ya no se reconoce. Revisá $Instalada antes de continuar."
        ${EndIf}
        StrCpy $Instalada ""
        StrCpy $SoloDatos 1
      ${EndIf}
    ${ElseIf} ${FileExists} "${RAIZ}\app\version.txt"
      StrCpy $Instalada "${RAIZ}"
    ${ElseIf} $VersionAnterior != ""
      !insertmacro Fallo "Falta la ubicación de la demo registrada. Revisá su carpeta antes de continuar."
    ${ElseIf} ${FileExists} "${DATOS}\postgres.key"
    ${OrIf} ${FileExists} "${DATOS}\sesion.lock"
    ${OrIf} ${FileExists} "${DATOS}\postgres\PG_VERSION"
      StrCpy $SoloDatos 1
    ${EndIf}
  ${EndIf}
  ${If} $Instalada != ""
    ${If} $0 != ""
    ${AndIf} $0 != '"$Instalada\Desinstalar.exe"'
      !insertmacro Fallo "La carpeta y el desinstalador registrados para este usuario no coinciden."
    ${EndIf}
    ${If} $VersionAnterior == ""
      FileOpen $1 "$Instalada\app\version.txt" r
      FileRead $1 $2
      FileClose $1
      ${TrimNewLines} $2 $VersionAnterior
    ${EndIf}
    ${If} $VersionAnterior == "${VERSION}"
      StrCpy $Inventario "$PLUGINSDIR\actual.gz"
    ${ElseIf} $VersionAnterior == "0.1.5"
    ${OrIf} $VersionAnterior == "0.1.6"
    ${OrIf} $VersionAnterior == "0.1.7"
    ${OrIf} $VersionAnterior == "0.1.8"
      StrCpy $Inventario "$PLUGINSDIR\archivos-$VersionAnterior.sha256.gz"
    ${Else}
      !insertmacro Fallo "No se reconoce la versión instalada. Usá el instalador que le corresponde."
    ${EndIf}
    StrCpy $INSTDIR $Instalada
    ClearErrors
    ReadRegDWORD $1 HKCU "${REGKEY}" "AccesoEscritorio"
    ${IfNot} ${Errors}
      StrCpy $Preferencia $1
    ${ElseIf} $PreferenciaGuardada == 0
    ${OrIf} $PreferenciaGuardada == 1
      StrCpy $Preferencia $PreferenciaGuardada
    ${ElseIfNot} ${FileExists} "$DESKTOP\La Montaña Demo.lnk"
      StrCpy $Preferencia 0
    ${EndIf}
  ${EndIf}
FunctionEnd
Function un.onInit
  SetSilent normal
  SetShellVarContext current
  ReadRegStr $Instalada HKCU "${REGKEY}" "InstallLocation"
  ReadRegStr $0 HKCU "${REGKEY}" "UninstallString"
  ReadRegStr $1 HKCU "${REGKEY}" "DisplayVersion"
  ${If} $Instalada == ""
  ${OrIf} $Instalada != $INSTDIR
  ${OrIf} $0 != '"$INSTDIR\Desinstalar.exe"'
  ${OrIf} $1 != "${VERSION}"
    !insertmacro Fallo "La carpeta o la versión registrada cambió. Abrí el instalador de la demo para continuar."
  ${EndIf}
  !insertmacro Exclusivo
FunctionEnd
Section "Uninstall"
  InitPluginsDir
  SetOutPath "$PLUGINSDIR"
  File /oname=actual.gz "${INVENTARIO}"
  File archivos-0.1.*.sha256.gz
  File /oname=node.exe "${NODO}"
  StrCpy $Destino $INSTDIR
  StrCpy $Inventario "$PLUGINSDIR\actual.gz"
  StrCpy $Operacion "retirar"
  StrCpy $Preferencia 0
  !insertmacro Gestionar
  !insertmacro FinalizarRetiro
SectionEnd
