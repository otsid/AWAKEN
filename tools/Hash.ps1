function Get-AwakenSha256([string]$Path) {
    $hash=[Security.Cryptography.SHA256]::Create()
    try {
        $file=[IO.File]::OpenRead((Resolve-Path -LiteralPath $Path).Path)
        try { [BitConverter]::ToString($hash.ComputeHash($file)).Replace('-','') }
        finally { $file.Dispose() }
    } finally { $hash.Dispose() }
}
