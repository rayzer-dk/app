$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
$source=[Convert]::FromBase64String((Get-Content (Join-Path $PSScriptRoot 'Sonora.png.base64') -Raw))
$mem=[IO.MemoryStream]::new($source)
$original=[Drawing.Image]::FromStream($mem)
$sizes=@(16,24,32,48,64,96,128,256)
$images=@()
foreach($size in $sizes){
  $bmp=[Drawing.Bitmap]::new($size,$size,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g=[Drawing.Graphics]::FromImage($bmp)
  $g.InterpolationMode=[Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
  $g.Clear([Drawing.Color]::Transparent)
  $g.DrawImage($original,0,0,$size,$size)
  $buffer=[IO.MemoryStream]::new()
  $bmp.Save($buffer,[Drawing.Imaging.ImageFormat]::Png)
  $images+=,@{Size=$size;Bytes=$buffer.ToArray()}
  $buffer.Dispose();$g.Dispose();$bmp.Dispose()
}
$target=Join-Path $PSScriptRoot '..\Sonora\Sonora.ico'
$writer=[IO.BinaryWriter]::new([IO.File]::Create($target))
try{
  $writer.Write([uint16]0);$writer.Write([uint16]1);$writer.Write([uint16]$images.Count)
  $offset=6+16*$images.Count
  foreach($entry in $images){
    $side=if($entry.Size -eq 256){0}else{$entry.Size}
    $writer.Write([byte]$side);$writer.Write([byte]$side);$writer.Write([byte]0);$writer.Write([byte]0)
    $writer.Write([uint16]1);$writer.Write([uint16]32)
    $writer.Write([uint32]$entry.Bytes.Length);$writer.Write([uint32]$offset)
    $offset+=$entry.Bytes.Length
  }
  foreach($entry in $images){$writer.Write([byte[]]$entry.Bytes)}
}finally{$writer.Dispose();$original.Dispose();$mem.Dispose()}
