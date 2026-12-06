#Requires -Version 7.4
param(
    [ValidateRange(1, 65535)]
    [int]$Port = 5173
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $projectRoot '.env'
if (Test-Path -LiteralPath $envPath) {
    Write-Output 'Using the existing .env file.'
    return
}

$template = Get-Content -Raw -LiteralPath (Join-Path $projectRoot '.env.example')
$rootPassword = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$databasePassword = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$signingKey = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$settings = $template.Replace('replace-with-a-root-password', $rootPassword).
    Replace('replace-with-an-app-password', $databasePassword).
    Replace('replace-with-a-base64-signing-key', $signingKey).
    Replace('PLANTPLAN_PORT=5173', "PLANTPLAN_PORT=$Port").
    Replace('http://127.0.0.1:5173', "http://127.0.0.1:$Port")

$stream = [IO.File]::Open($envPath, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
try {
    $stream.Write([Text.Encoding]::UTF8.GetBytes($settings))
} finally {
    $stream.Dispose()
}
Write-Output 'Created .env with separate database passwords and a JWT signing key.'
