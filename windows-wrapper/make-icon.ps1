$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$bitmap = New-Object System.Drawing.Bitmap(64,64)
$graphics = [System.Drawing.Graphics]::FromImage($bitmap)
$graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$graphics.ScaleTransform(2,2)
$path = New-Object System.Drawing.Drawing2D.GraphicsPath
$path.AddArc(0,0,12,12,180,90)
$path.AddArc(20,0,12,12,270,90)
$path.AddArc(20,20,12,12,0,90)
$path.AddArc(0,20,12,12,90,90)
$path.CloseFigure()
$coral = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255,116,112))
$dark = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(18,18,21))
$font = New-Object System.Drawing.Font('Arial',24,[System.Drawing.FontStyle]::Bold,[System.Drawing.GraphicsUnit]::Pixel)
$graphics.FillPath($coral,$path)
$graphics.DrawString('G',$font,$dark,3,1)
$ms = New-Object System.IO.MemoryStream
$bitmap.Save($ms,[System.Drawing.Imaging.ImageFormat]::Png)
$png=$ms.ToArray()
$out=[System.IO.File]::Create((Join-Path $PSScriptRoot 'groovio.ico'))
$writer=New-Object System.IO.BinaryWriter($out)
$writer.Write([uint16]0); $writer.Write([uint16]1); $writer.Write([uint16]1)
$writer.Write([byte]64); $writer.Write([byte]64); $writer.Write([byte]0); $writer.Write([byte]0)
$writer.Write([uint16]1); $writer.Write([uint16]32); $writer.Write([uint32]$png.Length); $writer.Write([uint32]22)
$writer.Write($png); $writer.Dispose()
$graphics.Dispose(); $bitmap.Dispose(); $path.Dispose(); $font.Dispose(); $coral.Dispose(); $dark.Dispose(); $ms.Dispose()
