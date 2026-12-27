$ErrorActionPreference = "Stop"

$Commit = "f02aa5bd4d07417e04e51f51ab0f21a7b6785263"
$Url = "https://raw.githubusercontent.com/axolotl-pm/BedrockData/$Commit/canonical_block_states.nbt"
$Dest = "data/bedrock/1.26.70/canonical_block_states.nbt"
$Sha256 = "51DD86845922794A3973AEED9B84A88BE596B048255757DD9F880112AAC9C9D6"

$Parent = Split-Path -Parent $Dest
New-Item -ItemType Directory -Force -Path $Parent | Out-Null
Write-Host "Downloading canonical Bedrock block palette..."
$Temp = "$Dest.$([guid]::NewGuid()).tmp"
try {
    Invoke-WebRequest -Uri $Url -OutFile $Temp
    if ((Get-FileHash -LiteralPath $Temp).Hash -ne $Sha256) {
        throw "Downloaded palette checksum does not match"
    }
    Move-Item -LiteralPath $Temp -Destination $Dest -Force
} finally {
    if (Test-Path -LiteralPath $Temp) { Remove-Item -LiteralPath $Temp -Force }
}

Write-Host "Installed $Dest ($((Get-Item -LiteralPath $Dest).Length) bytes)"
