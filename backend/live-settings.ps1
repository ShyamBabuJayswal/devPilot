# Prepares the settings for the online version. Keys stay in .env and on your clipboard, and are never shown.
# Usage: live-settings.ps1 github   saves the online GitHub login
#                                  (optional, only to also keep the login on your own computer)
#        live-settings.ps1 render   copies the settings of the backend, to paste in Render
#        live-settings.ps1 vercel   copies the settings of the website, to paste in Vercel
param([Parameter(Mandatory)][ValidateSet('github', 'render', 'vercel')][string]$Step, [string]$File)

# Set here, because Windows PowerShell does not know the script's folder yet in the line above.
if (-not $File) { $File = Join-Path $PSScriptRoot '.env' }
if (-not (Test-Path $File)) {
    Write-Host "There is no settings file at $File" -ForegroundColor Yellow
    exit 1
}

function Wait-Copied([string]$Pattern, [string]$Text) {
    Write-Host $Text
    $end = (Get-Date).AddMinutes(15)
    while ((Get-Date) -lt $end) {
        $value = "$(Get-Clipboard -Raw)".Trim()
        if ($value -cmatch $Pattern) { return $value }
        Start-Sleep -Milliseconds 500
    }
    Write-Host 'Nothing was saved, because nothing that fits was copied in 15 minutes.' -ForegroundColor Yellow
    exit 1
}

function Read-Settings {
    $all = @{}
    foreach ($line in Get-Content $File) {
        if ($line -match '^([A-Z_]+)=(.*)$') { $all[$Matches[1]] = $Matches[2].Trim() }
    }
    return $all
}

function Save-Settings($Values) {
    $lines = @(Get-Content $File)
    foreach ($entry in $Values.GetEnumerator()) {
        $lines = @($lines | Where-Object { $_ -notmatch "^$($entry.Key)=" }) + "$($entry.Key)=$($entry.Value)"
    }
    Set-Content $File $lines -Encoding ascii
}

function Read-Site([string]$Name, [string]$Text, [string]$Pattern) {
    $saved = (Read-Settings)[$Name]
    if ($saved) { return $saved }
    do { $site = (Read-Host $Text).Trim().TrimEnd('/') } until ($site -match $Pattern)
    Save-Settings @{ $Name = $site }
    return $site
}

if ($Step -eq 'github') {
    $id = Wait-Copied '^(Ov23[A-Za-z0-9]{16}|[0-9a-f]{20})$' 'Step 1 of 2: copy the Client ID of the NEW GitHub app.'
    $secret = Wait-Copied '^[0-9a-f]{40}$' 'Got it. Step 2 of 2: press "Generate a new client secret" and copy it.'
    $old = Read-Settings
    if ($id -eq $old.GITHUB_CLIENT_ID) {
        Write-Host 'This is the app for your own computer. Make a new one for the online version.' -ForegroundColor Yellow
        exit 1
    }
    Save-Settings @{ LIVE_GITHUB_CLIENT_ID = $id; LIVE_GITHUB_CLIENT_SECRET = $secret }
    Write-Host 'Saved. You can close this window.' -ForegroundColor Green
    exit
}

$settings = Read-Settings
if (-not $settings.LIVE_PROXY_KEY) {
    # Lets the backend see that a request really comes from the website.
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    Save-Settings @{ LIVE_PROXY_KEY = -join ($bytes | ForEach-Object { $_.ToString('x2') }) }
}

if ($Step -eq 'render') {
    $site = Read-Site 'LIVE_WEBSITE' 'Type the address of the website, like https://devpilot.vercel.app' '^https://[a-z0-9.-]+$'
    $settings = Read-Settings
    # Without a GitHub app of its own, the online version uses the one from GITHUB_CLIENT_ID.
    $github = if ($settings.LIVE_GITHUB_CLIENT_SECRET) { 'LIVE_GITHUB' } else { 'GITHUB' }
    $lines = @(foreach ($name in 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'ADMIN_GITHUB_ID', 'MAIL_SCRIPT_URL',
            'MAIL_SCRIPT_SECRET', 'HELP_EMAIL', 'GOOGLE_CLIENT_ID', 'GOOGLE_CLIENT_SECRET',
            'GEMINI_API_KEY', 'OPENAI_API_KEY', 'TOKEN_ENCRYPTION_KEY', 'MONTHLY_LIMIT_USD') {
        if ($settings[$name] -and $settings[$name] -ne 'not-configured') { "$name=$($settings[$name])" }
    })
    $lines += "GITHUB_CLIENT_ID=$($settings["${github}_CLIENT_ID"])", "GITHUB_CLIENT_SECRET=$($settings["${github}_CLIENT_SECRET"])",
        "PROXY_KEY=$($settings.LIVE_PROXY_KEY)", "FRONTEND_URL=$site", 'COOKIE_SECURE=true',
        "LOGIN_CALLBACK=$site/login/oauth2/code/{registrationId}"
    $where = 'Render, under Environment, with "Add from .env"'
} else {
    $server = Read-Site 'LIVE_BACKEND' 'Type the address of the backend, like https://devpilot.onrender.com' '^https://[a-z0-9.-]+$'
    $lines = "BACKEND_URL=$server", "PROXY_KEY=$((Read-Settings).LIVE_PROXY_KEY)"
    $where = 'Vercel, under Environment Variables, in the first Key field'
}
Set-Clipboard ($lines -join "`r`n")
Write-Host "Copied $(@($lines).Count) settings: $(($lines | ForEach-Object { $_.Split('=')[0] }) -join ', ')" -ForegroundColor Green
Write-Host "Paste them in $where. Do not paste them in a chat."
Read-Host 'When you have pasted them, press Enter to empty the clipboard' | Out-Null
Set-Clipboard ' '
