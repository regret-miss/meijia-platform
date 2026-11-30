﻿﻿﻿﻿﻿﻿﻿﻿﻿# =====================================================================
# 手部校准演示照片上传脚本（dev-only）
# 用途：把 F:\nail_project 下的真实手部照片压成约 900px 宽的 JPEG，
#       上传到 MinIO bucket `ruoyi` 的 nail/hand-photo/demo/ 前缀，
#       并输出每个对象的 object_key / sha256 / byte_size / width / height 清单。
# 密码来源：sys_oss_config（不打印、不落盘）。
# 依赖：PowerShell 5+ System.Drawing、Docker 内 minio 容器的 mc。
# =====================================================================
param(
  [string]$SourceDir = 'F:\nail_project\prelabel\valid_gold',
  [string]$WorkDir = (Join-Path $env:TEMP 'nail-demo-hand-photos'),
  [string]$MysqlExe = 'C:\Program Files\MySQL\MySQL Server 9.7\bin\mysql.exe',
  [string]$MinioContainer = 'ruoyi-ai-minio',
  [string]$Bucket = 'ruoyi',
  [string]$KeyPrefix = 'nail/hand-photo/demo',
  [int]$TargetWidth = 900
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

# 每个档案 2 张（LEFT/RIGHT）；photo id 即 object id。顺序即 photo id 递增顺序。
$plan = @(
  '810000000000000295|LEFT|n0000170.jpg',
  '810000000000000295|RIGHT|n0001157.jpg',
  '810000000000000296|LEFT|n0001535.jpg',
  '810000000000000296|RIGHT|n0000502.jpg',
  '810000000000000305|LEFT|n0001868.jpg',
  '810000000000000305|RIGHT|n0000969.jpg',
  '810000000000000306|LEFT|n0000318.jpg',
  '810000000000000306|RIGHT|n0000590.jpg',
  '810000000000000307|LEFT|n0000434.jpg',
  '810000000000000307|RIGHT|n0001222.jpg'
)

# photo id 起始块：812000000000000001 递增
$photoSeq = 812000000000000001L

if (-not (Test-Path $WorkDir)) { New-Item -ItemType Directory -Path $WorkDir | Out-Null }

function Convert-ToJpeg900 {
  param([string]$InPath, [string]$OutPath, [int]$Width)
  $img = [System.Drawing.Image]::FromFile($InPath)
  try {
    $w = $Width
    $h = [int][Math]::Round($img.Height * ($Width / [double]$img.Width))
    $bmp = New-Object System.Drawing.Bitmap($w, $h)
    $graphics = [System.Drawing.Graphics]::FromImage($bmp)
    try {
      $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
      $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
      $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
      $graphics.DrawImage($img, 0, 0, $w, $h)
      $codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq 'image/jpeg' }
      $params = New-Object System.Drawing.Imaging.EncoderParameters(1)
      $params.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, 85L)
      $bmp.Save($OutPath, $codec, $params)
    } finally {
      $graphics.Dispose(); $bmp.Dispose()
    }
  } finally { $img.Dispose() }
}

# MinIO 凭据：从 sys_oss_config 读取，仅存在于本次进程内存。
$env:MYSQL_PWD = '123456'
$secret = (& $MysqlExe --host=127.0.0.1 --user=root --database=ruoyi-ai --default-character-set=utf8mb4 -N -B `
  -e "SELECT secret_key FROM sys_oss_config WHERE config_key='minio' LIMIT 1;").Trim()
$access = (& $MysqlExe --host=127.0.0.1 --user=root --database=ruoyi-ai --default-character-set=utf8mb4 -N -B `
  -e "SELECT access_key FROM sys_oss_config WHERE config_key='minio' LIMIT 1;").Trim()
$endpoint = (& $MysqlExe --host=127.0.0.1 --user=root --database=ruoyi-ai --default-character-set=utf8mb4 -N -B `
  -e "SELECT endpoint FROM sys_oss_config WHERE config_key='minio' LIMIT 1;").Trim()
if ([string]::IsNullOrWhiteSpace($secret) -or [string]::IsNullOrWhiteSpace($access)) { throw 'MinIO 凭据读取失败' }
Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue

& docker exec $MinioContainer mc alias set nailminio "http://$endpoint" $access $secret --api S3v4 | Out-Null
& docker exec $MinioContainer mc mb --ignore-existing "nailminio/$Bucket" | Out-Null

$manifest = @()
foreach ($row in $plan) {
  $parts = $row.Split('|')
  $profileId = $parts[0]; $side = $parts[1]; $sourceFile = $parts[2]
  $src = Join-Path $SourceDir $sourceFile
  if (-not (Test-Path $src)) { throw "源图片不存在: $src" }
  $photoId = [string]$photoSeq
  $fileName = "$photoId.jpg"
  $localOut = Join-Path $WorkDir $fileName
  Convert-ToJpeg900 -InPath $src -OutPath $localOut -Width $TargetWidth

  $key = "$KeyPrefix/$photoId.jpg"
  & docker cp $localOut "${MinioContainer}:/tmp/$fileName" | Out-Null
  & docker exec $MinioContainer mc cp --quiet "/tmp/$fileName" "nailminio/$Bucket/$key" | Out-Null
  & docker exec $MinioContainer rm -f "/tmp/$fileName" | Out-Null

  $sha = (Get-FileHash -Algorithm SHA256 -Path $localOut).Hash.ToLower()
  $bytes = (Get-Item $localOut).Length
  $img2 = [System.Drawing.Image]::FromFile($localOut)
  try { $iw = $img2.Width; $ih = $img2.Height } finally { $img2.Dispose() }

  $manifest += [pscustomobject]@{
    objectId  = $photoId
    profileId = $profileId
    handSide  = $side
    objectKey = $key
    sha256    = $sha
    byteSize  = [int]$bytes
    width     = [int]$iw
    height    = [int]$ih
    source    = $sourceFile
  }
  $photoSeq++
}

$manifest | ConvertTo-Json -Depth 4 | Write-Output