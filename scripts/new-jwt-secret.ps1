# Print a random JWT secret (OPS-07). Output only to the screen; never saved to a file.
# 48 random bytes -> Base64 = 64 chars (>= 32 bytes as UTF-8, which the app requires).
$bytes = New-Object byte[] 48
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$secret = [Convert]::ToBase64String($bytes)
if ([System.Text.Encoding]::UTF8.GetByteCount($secret) -lt 32) { throw 'secret too short' }
Write-Output $secret
