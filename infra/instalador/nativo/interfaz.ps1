Add-Type -AssemblyName @('System.Windows.Forms','System.Drawing')
[Windows.Forms.Application]::EnableVisualStyles()

# El EXE aporta la ventana exterior. Al abrir Mantenimiento desde Inicio se usa el
# mismo formulario con su propia ventana. Los campos siguen en el proceso del motor.
function Initialize-Wizard([long]$Handle) {
    if (!$Handle) { return }
    # El directorio temporal de NSIS también contiene un complemento llamado System.dll.
    # Elegir las bibliotecas administradas de Windows mediante sus rutas reales.
    $references = @([ComponentModel.Component].Assembly.Location,
                    [Windows.Forms.Form].Assembly.Location, [Drawing.Point].Assembly.Location)
    Add-Type -ReferencedAssemblies $references -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Windows.Forms;

public static class LmWizardWindow {
    [DllImport("user32", CharSet = CharSet.Unicode)]
    static extern IntPtr FindWindowEx(IntPtr parent, IntPtr after, string cls, string title);
    [DllImport("user32")] public static extern IntPtr GetDlgItem(IntPtr parent, int id);
    [DllImport("user32")] static extern IntPtr SetParent(IntPtr child, IntPtr parent);
    [DllImport("user32")] static extern IntPtr GetParent(IntPtr child);
    [DllImport("user32")] public static extern bool IsWindow(IntPtr window);
    [DllImport("user32")] static extern bool GetClientRect(IntPtr window, out Rect rect);
    [DllImport("user32")] static extern bool MoveWindow(IntPtr window, int x, int y, int width, int height, bool paint);
    [DllImport("user32", CharSet = CharSet.Unicode)]
    static extern IntPtr SendMessage(IntPtr window, uint message, IntPtr wParam, string text);
    [DllImport("user32", CharSet = CharSet.Unicode)]
    public static extern bool SetProp(IntPtr window, string name, IntPtr value);
    [DllImport("user32", CharSet = CharSet.Unicode)]
    public static extern IntPtr GetProp(IntPtr window, string name);
    [DllImport("user32", CharSet = CharSet.Unicode)]
    public static extern IntPtr RemoveProp(IntPtr window, string name);
    [DllImport("user32")] static extern bool EnableWindow(IntPtr window, bool enable);
    [DllImport("user32", CharSet = CharSet.Unicode)]
    static extern bool PostMessage(IntPtr window, uint message, IntPtr wParam, IntPtr lParam);
    [StructLayout(LayoutKind.Sequential)] struct Rect { public int Left, Top, Right, Bottom; }

    [DllImport("user32")] static extern IntPtr GetWindowDpiAwarenessContext(IntPtr window);
    [DllImport("user32")] static extern IntPtr SetThreadDpiAwarenessContext(IntPtr context);

    public static IntPtr FindHost(IntPtr wizard) {
        // Medir el formulario y su contenedor en el mismo sistema de coordenadas.
        SetThreadDpiAwarenessContext(GetWindowDpiAwarenessContext(wizard));
        IntPtr page = IntPtr.Zero;
        while ((page = FindWindowEx(wizard, page, "#32770", null)) != IntPtr.Zero) {
            IntPtr host = GetDlgItem(page, 1999);
            if (host != IntPtr.Zero) return host;
        }
        throw new InvalidOperationException("No se encontró el área del asistente.");
    }

    public static void Header(IntPtr wizard, string title) {
        SendMessage(GetDlgItem(wizard, 1037), 0x000C, IntPtr.Zero, title);
        SendMessage(GetDlgItem(wizard, 1038), 0x000C, IntPtr.Zero, "");
    }

    public static void Button(IntPtr wizard, int id, string text, bool enabled) {
        IntPtr button = GetDlgItem(wizard, id);
        SendMessage(button, 0x000C, IntPtr.Zero, text);
        EnableWindow(button, enabled);
    }

    public static void FocusButton(IntPtr wizard, int id) {
        PostMessage(wizard, 0x0028, GetDlgItem(wizard, id), new IntPtr(1)); // WM_NEXTDLGCTL
    }

    public static void Attach(IntPtr child, IntPtr host) {
        SetParent(child, host);
        Rect rect;
        if (GetParent(child) != host || !GetClientRect(host, out rect)
            || !MoveWindow(child, 0, 0, rect.Right, rect.Bottom, true))
            throw new InvalidOperationException("No se pudo mostrar el paso en el asistente.");
    }
}

// NSIS conserva sus botones. Sus clics y las teclas de los campos llegan al
// mismo punto. Un mensaje tardío no habilita acciones de una etapa posterior.
public sealed class LmWizardPage : Form {
    const string PropertyName = "LaMontana.Paso";
    IntPtr wizard, host, published;
    bool next, cancel, back;
    string nextText;
    public Control FirstField { get; set; }
    public Control LastField { get; set; }
    protected override CreateParams CreateParams {
        get { CreateParams value = base.CreateParams; value.ExStyle |= 0x00010000; return value; }
    }

    public void Publish(IntPtr window, IntPtr container, string caption, bool canNext, bool canCancel, bool canBack) {
        wizard = window; host = container; published = Handle;
        next = canNext; cancel = canCancel; back = canBack; nextText = caption;
        LmWizardWindow.Button(wizard, 1, caption, next);
        LmWizardWindow.Button(wizard, 2, "&Cancelar", cancel);
        LmWizardWindow.Button(wizard, 3, "< &Atrás", back);
        if (!LmWizardWindow.SetProp(host, PropertyName, published))
            throw new InvalidOperationException("No se pudieron conectar los botones del asistente.");
    }

    public void FollowFocus(Control field, Control label, ScrollableControl panel) {
        field.GotFocus += delegate {
            // El cuadro exterior también tramita Tab. Desplazar después del cambio
            // de foco para que el usuario vea el campo activo junto a su etiqueta.
            if (!panel.IsHandleCreated || panel.IsDisposed) return;
            panel.BeginInvoke((MethodInvoker)delegate {
                if (panel.IsDisposed || field.IsDisposed || !field.Focused) return;
                panel.ScrollControlIntoView(field);
                if (label.Top < 0 && field.Bottom - label.Top <= panel.ClientSize.Height)
                    panel.ScrollControlIntoView(label);
            });
        };
    }

    void Navigate(int action) {
        if (DialogResult != DialogResult.None) return;
        if (action == 1 && next) DialogResult = DialogResult.OK;
        else if (action == 2 && cancel) DialogResult = DialogResult.Cancel;
        else if (action == 3 && back) DialogResult = DialogResult.Retry;
        else if (action == 4 && FirstField != null) FirstField.Focus();
        else if (action == 5 && LastField != null) LastField.Focus();
    }

    protected override void WndProc(ref Message m) {
        if (m.Msg == 0x802A) { Navigate(m.WParam.ToInt32()); return; }
        base.WndProc(ref m);
    }

    protected override bool ProcessCmdKey(ref Message msg, Keys key) {
        ComboBox combo = ActiveControl as ComboBox;
        if (combo != null && combo.DroppedDown) return base.ProcessCmdKey(ref msg, key);
        if (key == Keys.Enter) { Navigate(1); return true; }
        if (key == Keys.Escape) { Navigate(2); return true; }
        if (key == Keys.Tab && LastField != null && LastField.Focused) {
            LmWizardWindow.FocusButton(wizard, back ? 3 : next ? 1 : 2); return true;
        }
        if (key == (Keys.Shift | Keys.Tab) && FirstField != null && FirstField.Focused) {
            LmWizardWindow.FocusButton(wizard, cancel ? 2 : next ? 1 : 3); return true;
        }
        return base.ProcessCmdKey(ref msg, key);
    }

    protected override bool ProcessMnemonic(char key) {
        if (next && IsMnemonic(key, nextText)) { Navigate(1); return true; }
        if (back && IsMnemonic(key, "&Atrás")) { Navigate(3); return true; }
        if (cancel && IsMnemonic(key, "&Cancelar")) { Navigate(2); return true; }
        return base.ProcessMnemonic(key);
    }

    protected override void Dispose(bool disposing) {
        if (disposing && host != IntPtr.Zero && LmWizardWindow.GetProp(host, PropertyName) == published)
            LmWizardWindow.RemoveProp(host, PropertyName);
        base.Dispose(disposing);
    }
}
'@
    $script:WizardWindow = [IntPtr]::new($Handle)
    $script:WizardHost = [LmWizardWindow]::FindHost($script:WizardWindow)
    $script:WizardCanGoBack = $true
}

function Complete-Wizard([int]$Result,[string]$Url) {
    if (!$script:WizardHost -or $Result -ne 0 -or !$Url) { return }
    if ($Url -cnotmatch '\Ahttps://(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}/\z') {
        if ($Url -cnotmatch '^http://((?:[0-9]{1,3}\.){3}[0-9]{1,3}):([0-9]{1,5})/\z') { throw 'La dirección de la vidriera es inválida.' }
        $port = [int]$Matches[2]
        $ip = [Net.IPAddress]::Parse($Matches[1])
        if ($port -lt 1 -or $port -gt 65535 -or $ip.ToString() -cne $Matches[1]) { throw 'La dirección de la vidriera es inválida.' }
        if (![Net.IPAddress]::IsLoopback($ip)) {
            $addresses = foreach ($adapter in [Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()) {
                foreach ($address in $adapter.GetIPProperties().UnicastAddresses) { $address.Address }
            }
            if ($addresses -notcontains $ip) { throw 'La dirección de la vidriera no pertenece a este equipo.' }
        }
    }
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'resultado.ini'),"[resultado]`r`nurl=$Url`r`ncomprobante=$script:WizardReceipt`r`n",[Text.Encoding]::Unicode)
}

function Set-ContentWidth($Panel) {
    $width = [Math]::Max(80, $Panel.ClientSize.Width - $Panel.Padding.Horizontal - [Windows.Forms.SystemInformation]::VerticalScrollBarWidth - 8)
    foreach ($control in $Panel.Controls) {
        if ($control -is [Windows.Forms.Label]) { $control.MaximumSize = [Drawing.Size]::new($width,0) }
        else { $control.Width = $width }
    }
}

function New-WizardPage($Title,$Description,$Button,[switch]$Notice,[switch]$Progress) {
    $form = if ($script:WizardHost) { New-Object LmWizardPage } else { New-Object Windows.Forms.Form }
    $form.Text = "La Montaña · $Title"
    $form.Font = [Drawing.SystemFonts]::MessageBoxFont
    $form.AutoScaleMode = 'Dpi'
    if ($script:WizardHost) {
        $form.TopLevel = $false
        $form.FormBorderStyle = 'None'
        $form.ShowInTaskbar = $false
    } else {
        $form.StartPosition = 'CenterScreen'
        $form.ClientSize = New-Object Drawing.Size(590,465)
        $form.MinimumSize = New-Object Drawing.Size(430,310)
        if ($Progress) { $form.ControlBox = $false }
    }
    $unit = $form.Font.Height
    $panel = New-Object Windows.Forms.FlowLayoutPanel
    $panel.Dock = 'Fill'
    $panel.FlowDirection = 'TopDown'
    $panel.AutoScroll = $true
    $panel.WrapContents = $false
    $panel.Padding = [Windows.Forms.Padding]::new(6)
    $intro = New-Object Windows.Forms.Label
    $intro.AutoSize = $true
    $intro.Text = $Description
    $intro.UseMnemonic = $false
    $panel.Controls.Add($intro)

    $form.Controls.Add($panel)
    if (!$script:WizardHost) {
        $bar = New-Object Windows.Forms.FlowLayoutPanel
        $bar.Dock = 'Bottom'
        $bar.FlowDirection = 'RightToLeft'
        $bar.Height = $unit * 3
        $next = New-Object Windows.Forms.Button
        $next.Text = $Button
        $next.DialogResult = 'OK'
        $next.TabIndex = 0
        $next.Enabled = !$Progress
        $cancel = New-Object Windows.Forms.Button
        $cancel.Text = '&Cancelar'
        $cancel.DialogResult = 'Cancel'
        $cancel.TabIndex = 1
        $cancel.Enabled = !$Progress -and !$Notice
        foreach ($action in @($cancel,$next)) {
            $action.AutoSize = $true
            $action.MinimumSize = [Drawing.Size]::new(5 * $unit, $unit + 10)
            $bar.Controls.Add($action)
        }
        $form.Controls.Add($bar)
        $form.AcceptButton = $next
        if ($cancel.Enabled) { $form.CancelButton = $cancel }
    }
    $panel.Add_Resize({ Set-ContentWidth $this })
    return @{Form=$form; Panel=$panel; Intro=$intro; Title=$Title; Caption=$Button;
        CanGoBack=($script:WizardCanGoBack -and !$Progress -and !$Notice); CanContinue=(!$Progress); CanCancel=(!$Progress -and !$Notice)}
}

function Show-WizardWindow($Page) {
    $form = $Page.Form
    if ($script:WizardHost) {
        [LmWizardWindow]::Header($script:WizardWindow,$Page.Title)
        [LmWizardWindow]::Attach($form.Handle,$script:WizardHost)
        $form.Publish($script:WizardWindow,$script:WizardHost,$Page.Caption,$Page.CanContinue,$Page.CanCancel,$Page.CanGoBack)
    }
    $form.Show()
    Set-ContentWidth $Page.Panel
    $form.Refresh()
    [Windows.Forms.Application]::DoEvents()
}

function Show-Page($Title,$Description,$Fields,$Button='&Siguiente >',[switch]$Notice) {
    $page = New-WizardPage $Title $Description $Button -Notice:$Notice
    $form = $page.Form
    $panel = $page.Panel
    $controls = @{}
    try {
        foreach ($field in $Fields) {
            $label = New-Object Windows.Forms.Label
            $label.AutoSize = $true
            $label.Text = $field.Label
            $label.UseMnemonic = $false
            $label.Margin = [Windows.Forms.Padding]::new(3,7,3,1)
            $panel.Controls.Add($label)
            if ($field.Type -eq 'choice') {
                $box = New-Object Windows.Forms.ComboBox
                $box.DropDownStyle = 'DropDownList'
                [void]$box.Items.AddRange([object[]]$field.Values)
                $box.SelectedIndex = 0
                if ($field.Value) { $box.SelectedItem = $field.Value }
            } else {
                $box = New-Object Windows.Forms.TextBox
                $box.UseSystemPasswordChar = ($field.Type -eq 'password')
                $box.Text = [string]$field.Value
            }
            $box.AccessibleName = $field.Label
            $box.Name = $field.Key
            $controls[$field.Key] = $box
            $panel.Controls.Add($box)
            if ($script:WizardHost) { $form.FollowFocus($box,$label,$panel) }
        }

        if ($Fields.Count) { $form.ActiveControl = $controls[$Fields[0].Key] }
        if ($script:WizardHost) {
            if ($Fields.Count) {
                $form.FirstField = $controls[$Fields[0].Key]
                $form.LastField = $controls[$Fields[-1].Key]
            }
            Show-WizardWindow $page
            if ($form.FirstField) { [void]$form.FirstField.Focus() }
            else { [LmWizardWindow]::FocusButton($script:WizardWindow,1) }
            while ($form.DialogResult -eq 'None') {
                if (![LmWizardWindow]::IsWindow($script:WizardHost)) { throw [OperationCanceledException]::new('Se cerró el asistente.') }
                [Windows.Forms.Application]::DoEvents()
                [Threading.Thread]::Sleep(25)
            }
            $result = $form.DialogResult
        } else {
            Set-ContentWidth $panel
            $result = $form.ShowDialog()
        }

        if ($result -ne 'OK') {
            $exception = [OperationCanceledException]::new('Operación cancelada.')
            if ($result -eq 'Retry') { $exception.Data['WizardBack'] = $true }
            throw $exception
        }
        $values = @{}
        foreach ($key in $controls.Keys) { $values[$key] = $controls[$key].Text }
        return $values
    } finally { $form.Dispose() }
}

function Message([string]$Text,[string]$Title = 'La Montaña') {
    if ($script:WizardHost) {
        if (![LmWizardWindow]::IsWindow($script:WizardHost)) { return }
        Close-InstallationProgress
        $null = Show-Page $Title $Text @() '&Continuar' -Notice
    } else { [void][Windows.Forms.MessageBox]::Show($Text,$Title,'OK','Information') }
}

function Show-InstallationProgress($Text) {
    if (!$script:progressForm) {
        $page = New-WizardPage 'Preparando la imprenta' $Text 'Siguiente >' -Progress
        $meter = New-Object Windows.Forms.ProgressBar
        $meter.Style = 'Marquee'
        $meter.MarqueeAnimationSpeed = 45
        $page.Panel.Controls.Add($meter)
        $script:progressForm = $page.Form
        $script:progressLabel = $page.Intro
        Show-WizardWindow $page
    } else { $script:progressLabel.Text = $Text }
    $script:progressForm.Refresh()
    [Windows.Forms.Application]::DoEvents()
}

function Close-InstallationProgress {
    if ($script:progressForm) {
        $script:progressForm.Dispose()
        $script:progressForm = $null
        $script:progressLabel = $null
    }
}

function Read-Owner {
    $fields = @(
        @{Key='nombre';Label='Nombre'},@{Key='apellido';Label='Apellido'},@{Key='correo';Label='Correo del propietario'},
        @{Key='contrasena';Label='Contraseña (12 a 128 caracteres)';Type='password'},
        @{Key='confirmar';Label='Repetí la contraseña';Type='password'}
    )
    while ($true) {
        $values = Show-Page 'Crear la cuenta propietaria' 'Usá tu correo personal. Con esta cuenta vas a ingresar desde la vidriera, configurar tu imprenta y dar de alta al personal. Al terminar, se guardará un archivo personal con tu correo y contraseña inicial. Quien pueda leerlo podrá ingresar mientras esa clave siga vigente.' $fields 'Crear c&uenta'
        $problem = if (!$values.nombre.Trim() -or !$values.apellido.Trim()) { 'Completá tu nombre y apellido.' }
            elseif ($values.correo -notmatch '^[^\s@]+@[^\s@]+\.[^\s@]+$' -or $values.correo -eq 'soporteyg@yg-soluciones.com') { 'Ingresá un correo personal válido para el propietario.' }
            elseif ($values.contrasena.Length -lt 12 -or $values.contrasena.Length -gt 128) { 'Elegí una contraseña de entre 12 y 128 caracteres.' }
            elseif ($values.contrasena -cne $values.confirmar) { 'Las dos contraseñas deben coincidir.' }
        if (!$problem) {
            $values.Remove('confirmar')
            return $values
        }
        foreach ($field in $fields) { $field.Value = $values[$field.Key] }
        Message $problem 'Revisá la cuenta propietaria'
    }
}
