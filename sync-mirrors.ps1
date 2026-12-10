$ErrorActionPreference = 'Stop'
$frontend = Join-Path $PSScriptRoot 'minitai/frontend'
$extension = Join-Path $PSScriptRoot 'minitai/chrome-extension'
Get-ChildItem -LiteralPath $frontend -File |
    Where-Object { $_.Extension -in '.html', '.js', '.css' } |
    Copy-Item -Destination $PSScriptRoot -Force
Copy-Item -LiteralPath (Join-Path $frontend 'art') -Destination $PSScriptRoot -Recurse -Force
Copy-Item -LiteralPath (Join-Path $frontend 'media') -Destination $PSScriptRoot -Recurse -Force
Copy-Item -LiteralPath $extension -Destination $PSScriptRoot -Recurse -Force
