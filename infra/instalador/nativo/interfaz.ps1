Add-Type -AssemblyName System.Windows.Forms, System.Drawing
[Windows.Forms.Application]::EnableVisualStyles()

function Message([string]$Text, [string]$Title = 'La Montaña') {
    [void][Windows.Forms.MessageBox]::Show($Text, $Title, 'OK', 'Information')
}

# Campos en una columna desplazable. El botón principal y Cancelar siempre quedan visibles.
function Show-Page($Title, $Description, $Fields, $Button = 'Continuar', $Check = $null) {
    $form = New-Object Windows.Forms.Form
    $form.Text = "La Montaña · $Title"
    $form.StartPosition = 'CenterScreen'
    $form.AutoScaleMode = 'Dpi'
    $form.ClientSize = New-Object Drawing.Size(660,555)
    $form.MinimumSize = New-Object Drawing.Size(510,390)
    $form.Font = New-Object Drawing.Font('Segoe UI',10)
    $panel = New-Object Windows.Forms.FlowLayoutPanel
    $panel.Dock = 'Fill'; $panel.AutoScroll = $true; $panel.WrapContents = $false
    $panel.FlowDirection = 'TopDown'; $panel.Padding = New-Object Windows.Forms.Padding(14)
    $intro = New-Object Windows.Forms.Label
    $intro.AutoSize = $true; $intro.MaximumSize = New-Object Drawing.Size(570,0)
    $intro.Text = $Description; $panel.Controls.Add($intro)
    $controls = @{}
    foreach ($field in $Fields) {
        $label = New-Object Windows.Forms.Label
        $label.AutoSize = $true; $label.Text = $field.Label
        $label.Margin = New-Object Windows.Forms.Padding(3,9,3,2)
        $panel.Controls.Add($label)
        if ($field.Type -eq 'choice') {
            $box = New-Object Windows.Forms.ComboBox
            $box.DropDownStyle = 'DropDownList'
            [void]$box.Items.AddRange([object[]]$field.Values); $box.SelectedIndex = 0
        } elseif ($field.Type -eq 'terms') {
            $box = New-Object Windows.Forms.TextBox
            $box.Multiline = $true; $box.ReadOnly = $true; $box.ScrollBars = 'Vertical'
            $box.Height = 185; $box.Text = [IO.File]::ReadAllText($field.Path).Replace("`r`n","`n").Replace("`n","`r`n")
        } else {
            $box = New-Object Windows.Forms.TextBox
            $box.Text = [string]$field.Value
            $box.UseSystemPasswordChar = ($field.Type -eq 'password')
        }
        $box.Name = $field.Key; $box.AccessibleName = $field.Label
        $box.Width = 565; $controls[$field.Key] = $box; $panel.Controls.Add($box)
        if ($field.Type -eq 'terms') {
            $save = New-Object Windows.Forms.Button
            $save.Text = 'Guardar copia del acuerdo'; $save.AutoSize = $true
            $save.Tag = $field.Path
            $save.Add_Click({
                $dialog = New-Object Windows.Forms.SaveFileDialog
                $dialog.FileName = 'EULA-La-Montana.txt'; $dialog.Filter = 'Texto (*.txt)|*.txt'
                try { if ($dialog.ShowDialog() -eq 'OK') { [IO.File]::Copy($this.Tag,$dialog.FileName,$true) } } finally { $dialog.Dispose() }
            })
            $panel.Controls.Add($save)
            $notices = New-Object Windows.Forms.Button
            $notices.Text = 'Leer avisos de terceros'; $notices.AutoSize = $true
            $notices.Tag = (Join-Path $PSScriptRoot 'AVISOS-TERCEROS.txt')
            $notices.Add_Click({ Message ([IO.File]::ReadAllText($this.Tag)) 'Avisos de terceros' })
            $panel.Controls.Add($notices)
        }
    }
    $bar = New-Object Windows.Forms.FlowLayoutPanel
    $bar.Dock = 'Bottom'; $bar.Height = 55; $bar.FlowDirection = 'RightToLeft'; $bar.Padding = New-Object Windows.Forms.Padding(7)
    $ok = New-Object Windows.Forms.Button; $ok.AutoSize = $true; $ok.Text = $Button
    $ok.DialogResult = 'OK'
    $cancel = New-Object Windows.Forms.Button; $cancel.AutoSize = $true; $cancel.Text = 'Cancelar'; $cancel.DialogResult = 'Cancel'
    $bar.Controls.Add($ok); $bar.Controls.Add($cancel)
    if ($Check) {
        $agree = New-Object Windows.Forms.CheckBox
        $agree.Dock = 'Bottom'; $agree.Height = 65; $agree.Padding = New-Object Windows.Forms.Padding(14,3,12,3); $agree.Text = $Check
        $agree.Checked = $false; $ok.Enabled = $false
        $acceptanceName = $controls['nombre']
        $checkForm = { $ok.Enabled = $agree.Checked -and $acceptanceName.Text.Trim().Length -ge 2 -and $acceptanceName.Text.Trim().Length -le 150 }
        $agree.Add_CheckedChanged($checkForm)
        $acceptanceName.Add_TextChanged($checkForm)
    }
    $form.Controls.Add($panel)
    if ($Check) { $form.Controls.Add($agree) }
    $form.Controls.Add($bar)
    $form.AcceptButton = $ok; $form.CancelButton = $cancel
    try {
        if ($form.ShowDialog() -ne 'OK') { throw [OperationCanceledException]::new('Operación cancelada.') }
        $values = @{}
        foreach ($key in $controls.Keys) { $values[$key] = $controls[$key].Text }
        return $values
    } finally { $form.Dispose() }
}

function Show-InstallationProgress($Text) {
    if (!$script:progressForm) {
        $script:progressForm = New-Object Windows.Forms.Form
        $script:progressForm.Text = 'La Montaña · Preparando la imprenta'
        $script:progressForm.ClientSize = New-Object Drawing.Size(470,95)
        $script:progressForm.StartPosition = 'CenterScreen'
        $script:progressForm.FormBorderStyle = 'FixedDialog'; $script:progressForm.ControlBox = $false
        $script:progressLabel = New-Object Windows.Forms.Label
        $script:progressLabel.Dock = 'Fill'; $script:progressLabel.Padding = New-Object Windows.Forms.Padding(15)
        $script:progressLabel.Font = New-Object Drawing.Font('Segoe UI',10)
        $script:progressForm.Controls.Add($script:progressLabel)
        $script:progressForm.Show()
    }
    $script:progressLabel.Text = $Text
    $script:progressForm.Refresh()
    [Windows.Forms.Application]::DoEvents()
}

function Close-InstallationProgress {
    if ($script:progressForm) {
        $script:progressForm.Dispose()
        $script:progressForm = $null
    }
}

function Read-Agreement($Previous, $Root) {
    $description = 'Leé el acuerdo completo antes de instalar. La licencia prohíbe la reventa y ofrecer el software a terceros como servicio. Guardaremos localmente tu nombre, el carácter en que actuás, la fecha, la instalación y el texto aceptado.'
    if ($Previous) {
        $changes = @(Compare-Object ([IO.File]::ReadAllLines($Previous.FullName)) ([IO.File]::ReadAllLines((Join-Path $Root 'EULA.txt'))) | ForEach-Object {
            if ($_.SideIndicator -eq '=>') { 'Texto nuevo: ' + $_.InputObject } else { 'Texto anterior: ' + $_.InputObject }
        })
        Message ($changes -join [Environment]::NewLine) 'Cambios respecto del último acuerdo aceptado'
        $description = "Tu aceptación anterior se conserva. Revisá el nuevo texto completo. $description"
    }
    $values = Show-Page 'Acuerdo de licencia' $description @(
        @{Key='terms';Label='Acuerdo de licencia de La Montaña';Type='terms';Path=(Join-Path $Root 'EULA.txt')},
        @{Key='nombre';Label='Nombre y apellido de quien acepta por la imprenta'},
        @{Key='caracter';Label='Carácter en que actuás';Type='choice';Values=@('Titular','Representante autorizado')}
    ) 'Aceptar y continuar' 'Acepto el acuerdo de licencia de La Montaña y declaro que tengo facultades para hacerlo en nombre de la imprenta.'
    if ($values.nombre.Trim().Length -lt 2 -or $values.nombre.Trim().Length -gt 150) { throw 'Ingresá el nombre y apellido de quien acepta el acuerdo.' }
    return @{nombre=$values.nombre.Trim();caracter=$values.caracter}
}

function Read-Owner {
    do {
        $values = Show-Page 'Crear la cuenta propietaria' 'Esta cuenta administra tu imprenta. Después de ingresar desde la vidriera podrás configurar la empresa y crear empleados. El acceso de soporte queda desactivado.' @(
            @{Key='nombre';Label='Nombre'},@{Key='apellido';Label='Apellido'},@{Key='correo';Label='Correo del propietario'},
            @{Key='contrasena';Label='Contraseña (12 a 128 caracteres)';Type='password'},
            @{Key='confirmar';Label='Repetí la contraseña';Type='password'}
        ) 'Crear propietario'
        $valid = $values.nombre.Trim() -and $values.apellido.Trim() -and $values.correo -match '^[^\s@]+@[^\s@]+\.[^\s@]+$' -and
            $values.correo -ne 'soporteyg@yg-soluciones.com' -and $values.contrasena.Length -ge 12 -and $values.contrasena.Length -le 128 -and $values.contrasena -ceq $values.confirmar
        if (!$valid) { Message 'Revisá el nombre, el apellido, tu correo personal y las dos copias de la contraseña.' }
    } until ($valid)
    $values.Remove('confirmar')
    return $values
}
