Target amd64-unicode
Unicode true
ManifestDPIAware true
RequestExecutionLevel admin
!include "MUI2.nsh"
!include "nsDialogs.nsh"
!include "x64.nsh"
Name "La Montaña"
Caption "La Montaña · Instalación para imprentas"
BrandingText "YG Soluciones"
OutFile "${SALIDA}"
SetCompressor zlib
SetCompress off
VIProductVersion "${VERSION}.0"
VIAddVersionKey /LANG=1034 "ProductName" "La Montaña"
VIAddVersionKey /LANG=1034 "CompanyName" "YG Soluciones"
VIAddVersionKey /LANG=1034 "FileDescription" "Instalador comercial para Windows 11 x64"
VIAddVersionKey /LANG=1034 "FileVersion" "${VERSION}"
VIAddVersionKey /LANG=1034 "LegalCopyright" "Alejandro Herms y Agustín Tejero"

Var Perfil
Var Estado
Var Operacion
Var Aceptado
Var RadioStandard
Var Lista
Var Motor
Var Panel
Var Direccion
Var Comprobante
Var PsExe
Var TituloFinal
Var TextoFinal
Var BotonFinal

!define MUI_CUSTOMFUNCTION_GUIINIT AjustarBotones
!define MUI_CUSTOMFUNCTION_ABORT Cancelar
!define MUI_ICON "montana.ico"
!define MUI_WELCOMEFINISHPAGE_BITMAP "lateral.bmp"
!define MUI_WELCOMEPAGE_TITLE "Instalar La Montaña"
!define MUI_WELCOMEPAGE_TEXT "Instalá La Montaña en esta PC con Windows 11. Al terminar, vas a entrar por la vidriera de la imprenta desde tu navegador.$\r$\n$\r$\nVas a elegir un perfil, leer el acuerdo y crear la cuenta del propietario. Tené a mano el correo que usarás para administrar la imprenta."
!insertmacro MUI_PAGE_WELCOME
Page custom ElegirPerfil LeerPerfil
Page custom ElegirOperacion LeerOperacion
!define MUI_PAGE_HEADER_TEXT "Acuerdo de licencia de La Montaña"
!define MUI_PAGE_HEADER_SUBTEXT "Leé las condiciones para usar el programa en tu imprenta."
!define MUI_LICENSEPAGE_TEXT_TOP "Podés desplazarte por el acuerdo para leerlo completo."
!define MUI_LICENSEPAGE_TEXT_BOTTOM "Elegí «Sí, acepto» para continuar. También podés volver atrás o cancelar la instalación."
!define MUI_LICENSEPAGE_BUTTON "Sí, acepto"
!define MUI_PAGE_CUSTOMFUNCTION_PRE RequiereAcuerdo
!define MUI_PAGE_CUSTOMFUNCTION_SHOW MostrarAcuerdo
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE AceptarAcuerdo
!insertmacro MUI_PAGE_LICENSE "${RECURSOS}/EULA.txt"
Page custom Trabajar SalirTrabajo
!define MUI_FINISHPAGE_TITLE "$TituloFinal"
!define MUI_FINISHPAGE_TEXT "$TextoFinal"
!define MUI_FINISHPAGE_BUTTON "$BotonFinal"
!define MUI_PAGE_CUSTOMFUNCTION_SHOW AjustarCierre
!define MUI_PAGE_CUSTOMFUNCTION_LEAVE AbrirVidriera
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_LANGUAGE "Spanish"

Function .onInit
  IfSilent 0 +3
  SetErrorLevel 2
  Quit
  SetRegView 64
  ReadRegStr $0 HKLM "SOFTWARE\Microsoft\Windows NT\CurrentVersion" "CurrentBuildNumber"
  ${IfNot} ${RunningX64}
  ${OrIf} $0 < 22000
    MessageBox MB_OK|MB_ICONSTOP "Para instalar esta edición necesitás Windows 11 de 64 bits."
    SetErrorLevel 1
    Abort
  ${EndIf}
  StrCpy $Perfil "Standard"
  StrCpy $Motor 0
  StrCpy $PsExe "$SYSDIR\WindowsPowerShell\v1.0\powershell.exe"
  InitPluginsDir
  SetOutPath "$PLUGINSDIR"
  File "${RECURSOS}/EULA.txt"
  File "${RECURSOS}/AVISOS-TERCEROS.txt"
  File "${RECURSOS}/interfaz.ps1"
  File "${RECURSOS}/operaciones.ps1"
  File "${RECURSOS}/configuracion-funciones.ps1"
  File "${RECURSOS}/gestionar.ps1"
  File "${RECURSOS}/mantenimiento.ps1"
  File "${RECURSOS}/borrar-perfil.ps1"
  File "${RECURSOS}/primer-acceso.ps1"
  SetOutPath "$PLUGINSDIR\impresion"
  File "${RECURSOS}/impresion/preparar-windows.ps1"
  SetOutPath "$PLUGINSDIR"
FunctionEnd

Function ElegirPerfil
  !insertmacro MUI_HEADER_TEXT "Elegí el perfil de instalación" "Cada perfil guarda sus datos y cuentas por separado en esta PC."
  nsDialogs::Create 1018
  Pop $0
  ${NSD_CreateRadioButton} 0 4u 100% 14u "&Standard · Para tu imprenta"
  Pop $RadioStandard
  ${NSD_CreateLabel} 12u 21u -12u 38u "Usá la aplicación completa en esta misma PC. Podés empezar en local sin dominio ni correo configurado. Más adelante podés compartirla en tu red, publicar la vidriera y conectar el correo de la imprenta."
  Pop $0
  ${NSD_CreateRadioButton} 0 70u 100% 14u "&Desarrollo · Para hacer pruebas"
  Pop $1
  ${NSD_CreateLabel} 12u 87u -12u 38u "Probá la configuración en un entorno separado. Los mensajes quedan en un buzón de prueba de esta PC. Los datos que cargues pertenecen a este perfil."
  Pop $0
  ${If} $Perfil == "Standard"
    ${NSD_Check} $RadioStandard
    ${NSD_SetFocus} $RadioStandard
  ${Else}
    ${NSD_Check} $1
    ${NSD_SetFocus} $1
  ${EndIf}
  nsDialogs::Show
FunctionEnd

Function LeerPerfil
  ${NSD_GetState} $RadioStandard $0
  ${If} $0 == ${BST_CHECKED}
    StrCpy $Perfil "Standard"
  ${Else}
    StrCpy $Perfil "Desarrollo"
  ${EndIf}
  StrCpy $Aceptado ""
  Delete "$PLUGINSDIR\resultado.ini"
  nsExec::ExecToStack '"$PsExe" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -File "$PLUGINSDIR\gestionar.ps1" -Consultar -Perfil $Perfil -Huella ${HUELLA_EULA}'
  Pop $Estado
  Pop $0
  ${Select} $Estado
    ${Case} 10
      StrCpy $Operacion "Instalar"
    ${Case4} 11 12 13 14
      StrCpy $Operacion "Reparar"
    ${CaseElse}
      ReadINIStr $1 "$PLUGINSDIR\resultado.ini" "resultado" "error"
      ${If} $1 == ""
        StrCpy $1 "Windows no pudo leer el estado del perfil $Perfil. Comprobá que podés acceder a sus archivos."
      ${EndIf}
      MessageBox MB_ICONSTOP|MB_OK "$1"
      Abort
  ${EndSelect}
FunctionEnd

!define OP_REPARAR "Retomar, reparar o actualizar La Montaña"
!define OP_RESPALDAR "Crear un respaldo de la imprenta"
!define OP_RESTAURAR "Restaurar un respaldo de este perfil"
!define OP_CONFIGURAR "Configurar la red y el correo"
!define OP_IMPRESORAS "Preparar impresoras y controladores"
!define OP_COMPROBAR "Comprobar la publicación y el correo"
!define OP_DESINSTALAR "Desinstalar el programa y conservar los datos"
!define OP_BORRAR "Desinstalar el programa y borrar todos los datos"

Function ElegirOperacion
  ${If} $Estado != 11
  ${AndIf} $Estado != 12
  ${AndIf} $Estado != 13
  ${AndIf} $Estado != 14
    Abort
  ${EndIf}
  !insertmacro MUI_HEADER_TEXT "Mantenimiento de La Montaña" "Ya hay una instalación del perfil $Perfil en esta PC."
  nsDialogs::Create 1018
  Pop $0
  ${NSD_CreateLabel} 0 0 100% 20u "Elegí qué querés hacer con esta instalación."
  Pop $0
  ${NSD_CreateListBox} 0 20u 100% 72u ""
  Pop $Lista
  ${NSD_LB_AddString} $Lista "${OP_REPARAR}"
  ${If} $Estado == 11
  ${OrIf} $Estado == 12
  ${NSD_LB_AddString} $Lista "${OP_RESPALDAR}"
  ${NSD_LB_AddString} $Lista "${OP_RESTAURAR}"
  ${NSD_LB_AddString} $Lista "${OP_CONFIGURAR}"
  ${NSD_LB_AddString} $Lista "${OP_COMPROBAR}"
  ${NSD_LB_AddString} $Lista "${OP_IMPRESORAS}"
  ${NSD_LB_AddString} $Lista "${OP_DESINSTALAR}"
  ${EndIf}
  ${NSD_LB_AddString} $Lista "${OP_BORRAR}"
  ${NSD_LB_SelectString} $Lista "${OP_REPARAR}"
  ${NSD_CreateLabel} 0 98u 100% 32u "Si quedó pendiente la cuenta del propietario, elegí «Retomar, reparar o actualizar». Los respaldos guardan los datos y archivos de la imprenta."
  Pop $0
  ${NSD_SetFocus} $Lista
  nsDialogs::Show
FunctionEnd

Function LeerOperacion
  ${NSD_LB_GetSelection} $Lista $0
  ${Select} $0
    ${Case} "${OP_REPARAR}"
      StrCpy $Operacion "Reparar"
    ${Case} "${OP_RESPALDAR}"
      StrCpy $Operacion "Respaldar"
    ${Case} "${OP_RESTAURAR}"
      StrCpy $Operacion "Restaurar"
    ${Case} "${OP_CONFIGURAR}"
      StrCpy $Operacion "Configurar"
    ${Case} "${OP_IMPRESORAS}"
      StrCpy $Operacion "Impresoras"
    ${Case} "${OP_COMPROBAR}"
      StrCpy $Operacion "Comprobar"
    ${Case} "${OP_DESINSTALAR}"
      StrCpy $Operacion "Desinstalar"
    ${Case} "${OP_BORRAR}"
      StrCpy $Operacion "BorrarTodo"
    ${CaseElse}
      Abort
  ${EndSelect}
  StrCpy $Aceptado ""
FunctionEnd

Function RequiereAcuerdo
  ${If} $Operacion != "Instalar"
  ${AndIf} $Operacion != "Reparar"
    Abort
  ${EndIf}
  ${If} $Estado == 11
  ${OrIf} $Estado == 13
    Abort
  ${EndIf}
FunctionEnd

Function MostrarAcuerdo
  StrCpy $Aceptado ""
  ${If} $Estado == 12
  ${OrIf} $Estado == 14
    SendMessage $mui.LicensePage.TopText ${WM_SETTEXT} 0 "STR:Esta instalación necesita aceptar la versión del acuerdo que se muestra a continuación."
  ${EndIf}
FunctionEnd

Function AceptarAcuerdo
  StrCpy $Aceptado "${HUELLA_EULA}"
FunctionEnd

; Ejecutar sin bloquear el hilo de la ventana que aloja los formularios. El proceso
; conserva las credenciales en su propia memoria. Devuelve la URL y, si corresponde, el identificador del comprobante.
Function IniciarMotor
  StrCpy $0 '"$PsExe" -NoLogo -NoProfile -STA -ExecutionPolicy RemoteSigned -File "$PLUGINSDIR\gestionar.ps1" -Asistente $HWNDPARENT -Perfil $Perfil -Operacion $Operacion -Estado $Estado -Version ${VERSION} -Huella ${HUELLA_EULA}'
  ${If} $Aceptado != ""
    StrCpy $0 '$0 -Aceptado $Aceptado'
  ${EndIf}
  System::Call '*(&w${NSIS_MAX_STRLEN} r0) p.r1'
  ; STARTUPINFOW y PROCESS_INFORMATION para el ejecutable amd64.
  System::Alloc 104
  Pop $2
  System::Call '*$2(i 104)'
  System::Call '*(p 0, p 0, i 0, i 0) p.r3'
  System::Call 'kernel32::CreateProcessW(w "$PsExe", p r1, p 0, p 0, i 0, i 0x08000000, p 0, w "$SYSDIR\WindowsPowerShell\v1.0", p r2, p r3) i.r4'
  ${If} $4 != 0
    System::Call '*$3(p.r5, p.r6)'
    StrCpy $Motor $5
    System::Call 'kernel32::CloseHandle(p r6)'
  ${EndIf}
  System::Free $1
  System::Free $2
  System::Free $3
FunctionEnd

!macro HabilitarBotones disponible
  EnableWindow $mui.Button.Next ${disponible}
  EnableWindow $mui.Button.Back ${disponible}
  EnableWindow $mui.Button.Cancel ${disponible}
!macroend

; La ventana del motor sólo recibe una acción de navegación. Los datos de los
; campos se leen directamente del formulario cuando acepta la acción.
!macro NavegarEnPanel id
  System::Call 'user32::GetPropW(p $Panel, w "LaMontana.Paso") p.r0'
  ${If} $0 != 0
    System::Call 'user32::PostMessageW(p r0, i 0x802A, p ${id}, p 0)'
  ${EndIf}
!macroend

Function Trabajar
  !insertmacro MUI_HEADER_TEXT "Preparar La Montaña · $Perfil" "Revisá las opciones de este perfil antes de continuar."
  nsDialogs::Create 1018
  Pop $0
  ${NSD_AddExStyle} $0 ${WS_EX_CONTROLPARENT}
  ${NSD_CreateLabel} 0 0 100% 100% "Preparando el asistente…"
  Pop $Panel
  ${NSD_AddStyle} $Panel ${WS_CLIPCHILDREN}
  ${NSD_AddExStyle} $Panel ${WS_EX_CONTROLPARENT}
  System::Call 'user32::SetWindowLongPtrW(p $Panel, i -12, p 1999)'
  SetOutPath "$PLUGINSDIR"
  File /oname=inventario-instalador.sha256 "${INVENTARIO}"
  ${If} $Operacion == "Instalar"
  ${OrIf} $Operacion == "Reparar"
    ${IfNot} ${FileExists} "$PLUGINSDIR\contenido.zip"
      File /oname=contenido.zip "${CONTENIDO}"
    ${EndIf}
  ${EndIf}
  Delete "$PLUGINSDIR\resultado.ini"
  Call IniciarMotor
  ${If} $Motor == 0
    MessageBox MB_ICONSTOP|MB_OK "Windows no pudo abrir el asistente de configuración. Volvé a ejecutar el instalador."
    SetErrorLevel 1
    Quit
  ${EndIf}
  !insertmacro HabilitarBotones 0
  ${NSD_OnBack} AtrasEnPanel
  ${NSD_CreateTimer} ComprobarMotor 180
  nsDialogs::Show
FunctionEnd

Function AtrasEnPanel
  ${If} $Motor != 0
    !insertmacro NavegarEnPanel 3
    Abort
  ${EndIf}
FunctionEnd

Function SalirTrabajo
  ${If} $Motor != 0
    !insertmacro NavegarEnPanel 1
    Abort
  ${EndIf}
FunctionEnd

Function ComprobarMotor
  ${If} $Motor == 0
    Return
  ${EndIf}
  System::Call 'kernel32::WaitForSingleObject(p $Motor, i 0) i.r0'
  ${If} $0 == 258
    Return
  ${EndIf}
  ${NSD_KillTimer} ComprobarMotor
  System::Call 'kernel32::GetExitCodeProcess(p $Motor, *i .r1)'
  System::Call 'kernel32::CloseHandle(p $Motor)'
  StrCpy $Motor 0
  !insertmacro HabilitarBotones 1
  ${If} $1 == 3
    System::Call 'user32::PostMessageW(p $HWNDPARENT, i ${WM_COMMAND}, p 3, p 0)'
    Return
  ${ElseIf} $1 != 0
    ${If} $1 != 2
      ReadINIStr $2 "$PLUGINSDIR\resultado.ini" "resultado" "errorPresentado"
      ${If} $2 != 1
        ReadINIStr $2 "$PLUGINSDIR\resultado.ini" "resultado" "error"
        ${If} $2 == ""
          StrCpy $2 "Windows no pudo completar el paso (código $1). Volvé a abrir este instalador y elegí el mismo perfil para retomar."
        ${EndIf}
        MessageBox MB_ICONSTOP|MB_OK "$2"
      ${EndIf}
    ${EndIf}
    SetErrorLevel $1
    Quit
  ${EndIf}
  ReadINIStr $Direccion "$PLUGINSDIR\resultado.ini" "resultado" "url"
  ${If} $Operacion == "Instalar"
  ${OrIf} $Operacion == "Reparar"
    Call ComprobarDireccion
    StrCpy $TituloFinal "Tu imprenta está lista para configurar"
    StrCpy $TextoFinal "Abrí la vidriera e ingresá con la cuenta del propietario para configurar la imprenta y dar de alta al personal.$\r$\n$\r$\nDirección de la vidriera$\r$\n$Direccion$\r$\n$\r$\nTambién podés usar el acceso La Montaña - $Perfil de Windows."
    ${If} $Operacion == "Reparar"
      StrCpy $TituloFinal "La Montaña está lista"
      StrCpy $TextoFinal "Ya podés volver a la vidriera e ingresar con tu cuenta habitual.$\r$\n$\r$\nDirección de la vidriera$\r$\n$Direccion"
    ${EndIf}
    ReadINIStr $Comprobante "$PLUGINSDIR\resultado.ini" "resultado" "comprobante"
    ${If} $Comprobante != ""
      StrCpy $TextoFinal "Al continuar se abrirán la vidriera y el Bloc de notas con tu correo y contraseña inicial.$\r$\n$\r$\nPodés encontrar el archivo de consulta en:$\r$\n%LOCALAPPDATA%\LaMontana\Primer acceso\$Perfil\$Comprobante\Primer acceso.txt"
    ${EndIf}
    StrCpy $BotonFinal "Abrir La Montaña"
  ${Else}
    StrCpy $Direccion ""
    StrCpy $TituloFinal "Mantenimiento completado"
    StrCpy $TextoFinal "La operación del perfil $Perfil terminó. Podés volver al menú Mantenimiento desde Inicio o ejecutar este instalador para elegir otra operación."
    ${If} $Operacion == "Desinstalar"
      StrCpy $TextoFinal "Se retiró el programa del perfil $Perfil. La base de la imprenta, sus archivos, los respaldos y los acuerdos permanecen en esta PC."
    ${EndIf}
    ${If} $Operacion == "BorrarTodo"
      StrCpy $TituloFinal "Desinstalación completa"
      StrCpy $TextoFinal "Se eliminaron el programa y todos los datos locales del perfil $Perfil. Podés volver a ejecutar este instalador para comenzar una instalación nueva."
    ${EndIf}
    StrCpy $BotonFinal "Finalizar"
  ${EndIf}
  System::Call 'user32::PostMessageW(p $HWNDPARENT, i ${WM_COMMAND}, p 1, p 0)'
FunctionEnd

Function ComprobarDireccion
  ; El motor ya validó el origen. Solo abrir raíces HTTP IPv4 o HTTPS con nombre DNS.
  StrCpy $4 0
  StrCpy $1 7
  StrCpy $0 $Direccion 7
  StrCmp $0 "http://" direccionEsquemaListo
  StrCpy $0 $Direccion 8
  StrCmp $0 "https://" 0 direccionInvalida
  StrCpy $4 1
  StrCpy $1 8
  direccionEsquemaListo:
  StrCpy $0 $Direccion 1 -1
  StrCmp $0 "/" 0 direccionInvalida
  StrLen $0 $Direccion
  IntOp $0 $0 - 1
  IntCmp $1 $0 direccionInvalida 0 direccionInvalida
  ${DoWhile} $1 < $0
    StrCpy $2 $Direccion 1 $1
    StrCmp $2 "." siguiente
    ${If} $4 == 1
      StrCmp $2 "-" siguiente
      StrCpy $5 "abcdefghijklmnopqrstuvwxyz"
      StrCpy $6 0
      ${Do}
        StrCpy $7 $5 1 $6
        StrCmp $2 $7 siguiente
        IntOp $6 $6 + 1
      ${LoopWhile} $6 < 26
    ${Else}
      StrCmp $2 ":" siguiente
    ${EndIf}
    StrCpy $3 0
    ${Do}
      StrCmp $2 $3 siguiente
      IntOp $3 $3 + 1
    ${LoopWhile} $3 < 10
    Goto direccionInvalida
    siguiente:
    IntOp $1 $1 + 1
  ${Loop}
  Return
  direccionInvalida:
  MessageBox MB_ICONSTOP|MB_OK "El asistente no pudo confirmar la dirección de la vidriera. Podés retomar desde este mismo perfil."
  SetErrorLevel 1
  Quit
FunctionEnd

Function AjustarBotones
  ; Las medidas las proporciona el diálogo nativo con su fuente y DPI actuales.
  ; Cancelar conserva su posición. Dejamos margen para el redondeo de DPI.
  System::Alloc 16
  Pop $0
  System::Call 'user32::GetWindowRect(p $mui.Button.Next, p r0)'
  System::Call 'user32::MapWindowPoints(p 0, p $HWNDPARENT, p r0, i 2)'
  System::Call '*$0(i.r1, i.r2, i.r3, i.r4)'
  IntOp $5 $3 - $1
  IntOp $1 $1 - $5
  IntOp $3 $5 + $5
  IntOp $4 $4 - $2
  System::Call 'user32::MoveWindow(p $mui.Button.Next, i r1, i r2, i r3, i r4, i 1)'
  System::Call 'user32::GetWindowRect(p $mui.Button.Back, p r0)'
  System::Call 'user32::MapWindowPoints(p 0, p $HWNDPARENT, p r0, i 2)'
  System::Call '*$0(i.r1, i.r2, i.r3, i.r4)'
  System::Free $0
  IntOp $3 $3 - $1
  IntOp $4 $4 - $2
  IntOp $1 $1 - $5
  IntOp $6 $5 / 8
  IntOp $1 $1 - $6
  System::Call 'user32::MoveWindow(p $mui.Button.Back, i r1, i r2, i r3, i r4, i 1)'
FunctionEnd

Function AjustarCierre
  ShowWindow $mui.Button.Back ${SW_HIDE}
  EnableWindow $mui.Button.Back 0
FunctionEnd

Function AbrirVidriera
  ${If} $Direccion != ""
    ${If} $Comprobante != ""
      ; El directorio de plugins contiene un System.dll nativo de NSIS. El
      ; compilador de Add-Type debe resolver el ensamblado de .NET de Windows.
      SetOutPath "$SYSDIR"
      entregar:
      ClearErrors
      ExecWait '"$PsExe" -NoLogo -NoProfile -NonInteractive -WindowStyle Hidden -ExecutionPolicy RemoteSigned -File "$PLUGINSDIR\gestionar.ps1" -EntregarComprobante -Perfil $Perfil -Huella ${HUELLA_EULA}' $0
      IfErrors 0 +2
      StrCpy $0 1
      ${If} $0 == 0
        Return
      ${ElseIf} $0 == 2
        MessageBox MB_OK|MB_ICONINFORMATION "El comprobante está guardado, pero Windows no pudo abrir ambas ventanas. Encontrás Primer acceso.txt en la carpeta indicada en el asistente."
      ${Else}
        MessageBox MB_RETRYCANCEL|MB_ICONEXCLAMATION "Tu cuenta ya está creada. Windows no pudo entregar el comprobante. Elegí Reintentar o Cancelar para abrir la vidriera ahora. Podés retomar la entrega luego desde este usuario de Windows." IDRETRY entregar
      ${EndIf}
    ${EndIf}
    ExecShell "open" "$Direccion"
  ${EndIf}
FunctionEnd

Function Cancelar
  ${If} $Motor != 0
    !insertmacro NavegarEnPanel 2
    Abort
  ${EndIf}
  SetErrorLevel 2
FunctionEnd

Section
SectionEnd
