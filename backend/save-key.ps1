# Saves a key from the clipboard in .env without showing it.
# Usage: save-key.ps1 github, google, gemini, openai, database, gmail or email
param([ValidateSet('github', 'google', 'gemini', 'openai', 'database', 'gmail', 'email')][string]$Key = 'github', [string]$File = "$PSScriptRoot\.env")

# Waits until something that fits the pattern is copied. Stops after 15 minutes.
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

function Read-Address {
    do { $address = (Read-Host 'Type the email address that should get help messages').Trim() }
    until ($address -match '^[^@\s]+@[^@\s]+\.[^@\s]+$')
    return $address
}

$values = [ordered]@{}
if ($Key -eq 'github') {
    $values.GITHUB_CLIENT_SECRET = Wait-Copied '^[0-9a-f]{40}$' 'Now copy the new client secret on GitHub. This window saves it by itself.'
} elseif ($Key -eq 'google') {
    $values.GOOGLE_CLIENT_ID = Wait-Copied '^\d+-[a-z0-9]+\.apps\.googleusercontent\.com$' 'Step 1 of 2: copy the Client ID in Google Cloud.'
    $values.GOOGLE_CLIENT_SECRET = Wait-Copied '^GOCSPX-[A-Za-z0-9_-]{20,}$' 'Got it. Step 2 of 2: now copy the Client secret.'
} elseif ($Key -eq 'gmail') {
    $values.HELP_EMAIL = Read-Address
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes)
    $values.MAIL_SCRIPT_SECRET = -join ($bytes | ForEach-Object { $_.ToString('x2') })
    $code = [IO.File]::ReadAllText("$PSScriptRoot\gmail-mailer.gs").Replace('PUT-SECRET-HERE', $values.MAIL_SCRIPT_SECRET)
    # Notepad shows the code too, because the clipboard can be emptied by other programs.
    $copy = Join-Path ([IO.Path]::GetTempPath()) 'devpilot-gmail-code.txt'
    try {
        [IO.File]::WriteAllText($copy, $code)
        Start-Process notepad.exe -ArgumentList "`"$copy`""
        Set-Clipboard $code
        Write-Host 'The code is copied, and open in Notepad. Paste it at https://script.google.com/create in place of what is there.' -ForegroundColor Green
        $values.MAIL_SCRIPT_URL = Wait-Copied '^https://script\.google\.com/(a/macros/[^/\s]+|macros)/s/[A-Za-z0-9_-]{20,}/exec$' 'Then deploy it as a web app and copy the Web app URL. This window saves it by itself.'
    } finally {
        Remove-Item $copy -ErrorAction SilentlyContinue
    }
} elseif ($Key -eq 'email') {
    $values.HELP_EMAIL = Read-Address
    $values.RESEND_API_KEY = Wait-Copied '^re_[A-Za-z0-9_]{20,}$' 'Now copy the new API key in Resend. This window saves it by itself.'
} elseif ($Key -eq 'gemini') {
    $values.GEMINI_API_KEY = Wait-Copied '^(AIza[A-Za-z0-9_-]{35}|AQ\.[A-Za-z0-9_.-]{20,})$' 'Now copy the new API key in Google AI Studio. This window saves it by itself.'
} elseif ($Key -eq 'openai') {
    $values.OPENAI_API_KEY = Wait-Copied '^sk-[A-Za-z0-9_-]{20,}$' 'Now copy the new API key on OpenAI. This window saves it by itself.'
} else {
    $pattern = '^(?:psql )?[''"]?postgres(?:ql)?://(?<user>[^:/@\s]+):(?<password>[^@\s*]+)@(?<host>[^/:?\s]+\.neon\.tech)(?::\d+)?/(?<db>[^?\s''"]+)[^\s]*$'
    $value = Wait-Copied $pattern 'Now copy the connection string in Neon. This window saves it by itself.'
    $null = $value -cmatch $pattern
    # The app keeps its own connection pool, so it connects directly and not through Neon's pooler.
    $hostName = $Matches.host -replace '-pooler\.', '.'
    $values.DB_URL = "jdbc:postgresql://$hostName/$($Matches.db)?sslmode=require"
    $values.DB_USERNAME = [uri]::UnescapeDataString($Matches.user)
    $values.DB_PASSWORD = [uri]::UnescapeDataString($Matches.password)
}

$lines = @(Get-Content $File)
foreach ($entry in $values.GetEnumerator()) {
    $lines = @($lines | Where-Object { $_ -notmatch "^$($entry.Key)=" }) + "$($entry.Key)=$($entry.Value)"
}
Set-Content $File $lines -Encoding ascii
Write-Host "Saved $($values.Keys -join ', '). You can close this window." -ForegroundColor Green
