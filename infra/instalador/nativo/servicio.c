/* Servicio comercial de Windows. SCM inicia un supervisor por perfil. */
#define _UNICODE
#include <windows.h>
#include <stdio.h>
#include <wchar.h>

static SERVICE_STATUS_HANDLE scm;
static SERVICE_STATUS status = { .dwServiceType = SERVICE_WIN32_OWN_PROCESS };
static HANDLE stop_event;
static WCHAR *program, *data, *name;

static void report(DWORD state, DWORD error, DWORD wait) {
    status.dwCurrentState = state;
    status.dwWin32ExitCode = error;
    status.dwWaitHint = wait;
    status.dwControlsAccepted = state == SERVICE_RUNNING ? SERVICE_ACCEPT_STOP | SERVICE_ACCEPT_SHUTDOWN | SERVICE_ACCEPT_PRESHUTDOWN : 0;
    status.dwCheckPoint = wait ? status.dwCheckPoint + 1 : 0;
    SetServiceStatus(scm, &status);
}

static void WINAPI control(DWORD code) {
    if (code == SERVICE_CONTROL_STOP || code == SERVICE_CONTROL_SHUTDOWN || code == SERVICE_CONTROL_PRESHUTDOWN) SetEvent(stop_event);
}

static void WINAPI run(DWORD argc, LPWSTR *argv) {
    WCHAR java[2048], command[8192], sentinel[2048], log_path[2048];
    (void)argc; (void)argv;
    scm = RegisterServiceCtrlHandlerW(name, control);
    if (!scm) return;
    report(SERVICE_START_PENDING, 0, 10000);
    DWORD error = ERROR_INVALID_PARAMETER;
    HANDLE job = NULL, log = INVALID_HANDLE_VALUE, input = INVALID_HANDLE_VALUE;
    PROCESS_INFORMATION child = {0};
    STARTUPINFOW startup = { .cb = sizeof(STARTUPINFOW) };
    if (_snwprintf(java, 2048, L"%ls\\java\\bin\\java.exe", program) < 0 ||
        _snwprintf(command, 8192, L"\"%ls\" -Xmx64m -jar \"%ls\\supervisor.jar\" \"%ls\" \"%ls\"", java, program, program, data) < 0 ||
        _snwprintf(sentinel, 2048, L"%ls\\detener", data) < 0 ||
        _snwprintf(log_path, 2048, L"%ls\\supervisor.log", data) < 0) goto done;
    stop_event = CreateEventW(NULL, TRUE, FALSE, NULL);
    job = CreateJobObjectW(NULL, NULL);
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION limits = {0};
    limits.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
    if (!stop_event || !job || !SetInformationJobObject(job, JobObjectExtendedLimitInformation, &limits, sizeof(limits))) { error = GetLastError(); goto done; }
    if (!DeleteFileW(sentinel) && GetLastError() != ERROR_FILE_NOT_FOUND) { error = GetLastError(); goto done; }
    SECURITY_ATTRIBUTES inherit = { sizeof(SECURITY_ATTRIBUTES), NULL, TRUE };
    log = CreateFileW(log_path, FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE, &inherit, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    input = CreateFileW(L"NUL", GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE, &inherit, OPEN_EXISTING, 0, NULL);
    if (log == INVALID_HANDLE_VALUE || input == INVALID_HANDLE_VALUE) { error = GetLastError(); goto done; }
    startup.dwFlags = STARTF_USESTDHANDLES;
    startup.hStdOutput = log; startup.hStdError = log; startup.hStdInput = input;
    if (!CreateProcessW(java, command, NULL, NULL, TRUE, CREATE_SUSPENDED | CREATE_NO_WINDOW, NULL, program, &startup, &child)) { error = GetLastError(); goto done; }
    if (!AssignProcessToJobObject(job, child.hProcess) || ResumeThread(child.hThread) == (DWORD)-1) {
        error = GetLastError(); TerminateProcess(child.hProcess, error); goto done;
    }
    report(SERVICE_RUNNING, 0, 0);
    HANDLE events[] = {stop_event, child.hProcess};
    if (WaitForMultipleObjects(2, events, FALSE, INFINITE) == WAIT_OBJECT_0) {
        report(SERVICE_STOP_PENDING, 0, 90000);
        HANDLE request = CreateFileW(sentinel, GENERIC_WRITE, FILE_SHARE_READ, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
        if (request == INVALID_HANDLE_VALUE) { error = GetLastError(); goto done; }
        CloseHandle(request);
        for (int i = 0; i < 18; ++i) {
            if (WaitForSingleObject(child.hProcess, 5000) == WAIT_OBJECT_0) {
                DWORD rc; error = GetExitCodeProcess(child.hProcess, &rc) && rc == 0 ? 0 : ERROR_PROCESS_ABORTED;
                goto done;
            }
            report(SERVICE_STOP_PENDING, 0, (18-i)*5000);
        }
        error = ERROR_TIMEOUT;
    } else error = ERROR_PROCESS_ABORTED;
done:
    if (job) CloseHandle(job);
    if (log != INVALID_HANDLE_VALUE) CloseHandle(log);
    if (input != INVALID_HANDLE_VALUE) CloseHandle(input);
    if (child.hProcess) CloseHandle(child.hProcess);
    if (child.hThread) CloseHandle(child.hThread);
    report(SERVICE_STOPPED, error, 0);
    if (stop_event) CloseHandle(stop_event);
}

int wmain(int argc, wchar_t **argv) {
    if (argc != 4) return 2;
    name = argv[1]; program = argv[2]; data = argv[3];
    SERVICE_TABLE_ENTRYW table[] = {{name, run}, {NULL, NULL}};
    return StartServiceCtrlDispatcherW(table) ? 0 : 1;
}
