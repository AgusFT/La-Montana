/* Entrada de escritorio: argumentos cerrados y diagnóstico visible aun si PowerShell bloquea el script. */
#define _UNICODE
#include <windows.h>
#include <shellapi.h>
#include <wchar.h>
#include <stdio.h>

static void diagnostic(DWORD code) {
    WCHAR file[2048]; DWORD n=GetEnvironmentVariableW(L"LOCALAPPDATA",file,1900);
    if(!n||n>=1900)return;
    wcscat(file,L"\\LaMontana-mantenimiento.log");
    FILE *log=_wfopen(file,L"a"); if(log){SYSTEMTIME t;GetLocalTime(&t);
        fprintf(log,"%04d-%02d-%02d %02d:%02d:%02d Error de apertura Windows: %lu\n",t.wYear,t.wMonth,t.wDay,t.wHour,t.wMinute,t.wSecond,(unsigned long)code);fclose(log);}
}
static void message(const WCHAR *text) { MessageBoxW(NULL,text,L"La Montaña · Configuración",MB_OK|MB_ICONINFORMATION|MB_SETFOREGROUND|MB_TOPMOST); }
int WINAPI wWinMain(HINSTANCE a,HINSTANCE b,LPWSTR c,int d) {
    (void)a;(void)b;(void)c;(void)d;
    int count=0; LPWSTR *args=CommandLineToArgvW(GetCommandLineW(),&count);
    WCHAR folder[2048],escaped[4096],powershell[2048],params[8192],ticket[37]=L"";
    const WCHAR *profile=NULL,*action=L"Menu";
    if(count==3 && (!wcscmp(args[1],L"Standard")||!wcscmp(args[1],L"Desarrollo")) &&
       (!wcscmp(args[2],L"Menu")||!wcscmp(args[2],L"Desinstalar"))) { profile=args[1];action=args[2]; }
    else if(count==2) {
        const WCHAR *prefixes[]={L"lamontana-standard://local/",L"lamontana-desarrollo://local/"};
        for(int i=0;i<2;i++) {
            size_t n=wcslen(prefixes[i]);
            if(!wcsncmp(args[1],prefixes[i],n) && wcslen(args[1]+n)==36) {
                const WCHAR *v=args[1]+n; int ok=1;
                for(int j=0;j<36;j++)if(j==8||j==13||j==18||j==23){if(v[j]!=L'-')ok=0;}
                    else if(!((v[j]>=L'0'&&v[j]<=L'9')||(v[j]>=L'a'&&v[j]<=L'f')))ok=0;
                if(ok){wcscpy(ticket,v);profile=i==0?L"Standard":L"Desarrollo";}
            }
        }
    }
    if(!profile){message(L"El acceso no es válido. Abrí Configuración desde La Montaña o Mantenimiento desde Inicio.");LocalFree(args);return 2;}
    DWORD length=GetModuleFileNameW(NULL,folder,2048);
    if(!length||length>=2048){LocalFree(args);return 2;}
    WCHAR *slash=wcsrchr(folder,L'\\');if(!slash){LocalFree(args);return 2;}*slash=0;
    size_t at=0;for(size_t i=0;folder[i];i++){escaped[at++]=folder[i];if(folder[i]==L'\'')escaped[at++]=L'\'';}escaped[at]=0;
    if(!GetSystemDirectoryW(powershell,1900)){LocalFree(args);return 2;}
    wcscat(powershell,L"\\WindowsPowerShell\\v1.0\\powershell.exe");
    const WCHAR *script=ticket[0]?L"configuracion-local.ps1":L"gestionar.ps1";
    if(_snwprintf(params,8192,L"-NoLogo -NoProfile -STA -ExecutionPolicy RemoteSigned -WindowStyle Hidden -Command \"try { & '%ls\\%ls' -Perfil '%ls' %ls '%ls' } catch { try { Add-Content -LiteralPath ([IO.Path]::Combine($env:LOCALAPPDATA,'LaMontana-mantenimiento.log')) -Value ((Get-Date).ToString('s')+' Fallo al cargar la herramienta: '+$_.Exception.GetType().Name) } catch {}; Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.MessageBox]::Show(('No se pudo abrir La Montaña. '+$_.Exception.Message),'La Montaña'); exit 1 }\"",escaped,script,profile,ticket[0]?L"-Solicitud":L"-Accion",ticket[0]?ticket:action)<0){LocalFree(args);return 2;}
    SHELLEXECUTEINFOW run={.cbSize=sizeof(run),.fMask=SEE_MASK_NOCLOSEPROCESS|SEE_MASK_NOASYNC,.lpVerb=L"runas",.lpFile=powershell,.lpParameters=params,.lpDirectory=folder,.nShow=SW_HIDE};
    if(!ShellExecuteExW(&run)){DWORD error=GetLastError();diagnostic(error);message(error==ERROR_CANCELLED?L"Se canceló la autorización de Windows. No se aplicaron cambios.":L"Windows no pudo abrir la herramienta. Revisá los permisos o repará La Montaña con el instalador.");LocalFree(args);return 1;}
    if(run.hProcess){CloseHandle(run.hProcess);}
    LocalFree(args);return 0;
}
