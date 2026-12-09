param([Parameter(Mandatory=$true)][string]$OutputDirectory)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
# Use the genuine WiX 3 stock installer graphics, not a recreated Groovio mark.
# Original sources and MS-RL license are retained for redistribution.
$commit = 'b40e9a32c24033e11b77baf2c91a704382f898ed'
$base = "https://raw.githubusercontent.com/wixtoolset/wix3/$commit"
$dir = (New-Item -ItemType Directory -Force $OutputDirectory).FullName
$source = (New-Item -ItemType Directory -Force (Join-Path $dir 'source')).FullName
function Get-PinnedBlob([string]$path,[string]$name,[string]$hash) {
    $dest = Join-Path $source $name
    Invoke-WebRequest -Uri "$base/$path" -OutFile $dest
    $actual = (git hash-object --no-filters -- $dest).Trim()
    if ($LASTEXITCODE -ne 0 -or $actual -ne $hash) { throw "Original WiX asset failed integrity check: $name" }
    return $dest
}
$bannerPath = Get-PinnedBlob 'src/ext/UIExtension/wixlib/Bitmaps/bannrbmp.bmp' 'bannrbmp.bmp' '7401a39fdfd222a174c9ad9373dae97986c1fd39'
$dialogPath = Get-PinnedBlob 'src/ext/UIExtension/wixlib/Bitmaps/dlgbmp.bmp' 'dlgbmp.bmp' '4bfa09d99b2783ee616a761ae61ec5231a77319a'
$null = Get-PinnedBlob 'LICENSE.TXT' 'LICENSE.TXT' 'd4d316ef3cbe3b5197dae64e758655c7e62f28ea'
Set-Content (Join-Path $source 'SOURCE.txt') "WiX Toolset 3 stock WixUI artwork, commit $commit. Original bitmaps and Microsoft Reciprocal License are included. The Inno Setup assets are crops/resizes of these bitmaps."
$banner = [System.Drawing.Bitmap]::new($bannerPath)
$dialog = [System.Drawing.Bitmap]::new($dialogPath)
try {
    # WiX's banner contains its familiar red CD at the right edge.
    # Keep a square containing the entire logo and its original background.
    $side = [Math]::Min($banner.Width,$banner.Height)
    $logoCrop = [System.Drawing.Rectangle]::new(($banner.Width-$side),0,$side,$side)
    $small = [System.Drawing.Bitmap]::new(110,110,[System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($small)
    try {
        $g.Clear([System.Drawing.Color]::White)
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $g.DrawImage($banner,[System.Drawing.Rectangle]::new(0,0,110,110),$logoCrop,[System.Drawing.GraphicsUnit]::Pixel)
        $small.Save((Join-Path $dir 'wizard-small.bmp'),[System.Drawing.Imaging.ImageFormat]::Bmp)
    } finally { $g.Dispose(); $small.Dispose() }
    # WiX's welcome bitmap is a full-width dialog background. Its decorative
    # left-hand third is the artwork region; do not import the blank text area.
    $panelWidth = [int][Math]::Round($dialog.Width/3)
    $panel = [System.Drawing.Rectangle]::new(0,0,$panelWidth,$dialog.Height)
    $large = [System.Drawing.Bitmap]::new(328,628,[System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($large)
    try {
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $g.DrawImage($dialog,[System.Drawing.Rectangle]::new(0,0,328,628),$panel,[System.Drawing.GraphicsUnit]::Pixel)
        $large.Save((Join-Path $dir 'wizard-large.bmp'),[System.Drawing.Imaging.ImageFormat]::Bmp)
    } finally { $g.Dispose(); $large.Dispose() }
    # Ensure the header really contains red artwork, not a blank or wrong crop.
    $check = [System.Drawing.Bitmap]::new((Join-Path $dir 'wizard-small.bmp'))
    try {
        $red=0
        for ($y=0;$y -lt $check.Height;$y++) {
            for ($x=0;$x -lt $check.Width;$x++) {
                $c=$check.GetPixel($x,$y)
                if ($c.R -gt 100 -and $c.R -gt ($c.G+35) -and $c.R -gt ($c.B+35)) { $red++ }
            }
        }
        if ($red -lt 30) { throw 'Original red CD not present in header crop' }
        Write-Host "Original WiX red CD artwork verified ($red red pixels)"
    } finally { $check.Dispose() }
} finally { $banner.Dispose(); $dialog.Dispose() }
