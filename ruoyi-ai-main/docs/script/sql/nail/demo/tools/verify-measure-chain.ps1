﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿﻿# =====================================================================
# 测量链真机联调脚本（dev-only，可重复执行）
# 用途：对着真实运行的后端，用**真实手部照片**走通方案 §5.3/§5.4 的消费者链路：
#   短信登录 → 手部档案 → 上传真实照片（进 MinIO）→ HIGH_PRECISION 只看形状
#   → MANUAL 带标定线出毫米 → 校验「mm = px / pixelsPerMM」→ 确认（含重放幂等）
#   → 写入十指测量 → 提交复核 → **门店侧复核（判重拍 → 重传 → 判通过 → 消费者确认候选版本）**
#   → 取回照片字节（验对象存储读路径）→ 删除并重传照片（前端"重拍"走的就是这个接口）。
# 断言口径：pixelsPerMm 唯一来源在后端；本脚本只做算术对拍，不承诺绝对精度
#   （绝对精度要 M0 闸门：拍有参照物（8/12/16/20mm）的 A4 照片，由用户执行）。
# 依赖：后端已在 $BaseUrl 运行（spring.profiles.active=dev）、MySQL/Redis/MinIO 已起。
# =====================================================================
param(
  [string]$BaseUrl = 'http://127.0.0.1:6039',
  [string]$Phone = '13800000003',
  [string]$SiteKey = 'h5',
  # 技师/门店会话（走 satoken，不是消费者 token）。demo 账号由 seed-demo-data.sql 建：
  # 口令 Nail@Store123，绑「美甲店主」角色。satoken 的 clientid 头必须传 **client_id**
  # （不是 client_key 那个 'pc'），传错报"客户端ID与Token不匹配"。
  [string]$StaffUser = 'nail_store',
  [string]$StaffPassword = 'Nail@Store123',
  [string]$StaffClientId = 'e5cd7e4891bf95d1d19206ce24a7b32e',
  [string]$StaffTenant = '000000',
  [string]$LeftPhoto = 'F:\nail_project\prelabel\valid_gold\n0000170.jpg',
  # 默认右手照片选的是"五指都检得出来"的真实生活照（同一批里有的照片只出 4 枚或出 9 枚假阳，
  # 换照片时先在页面上确认检出数再当默认值）
  [string]$RightPhoto = 'G:\desktop\nail\c2c49171cb25fc621f550f5d1d96fdc0.jpg',
  [double]$KnownMm = 85.6,
  [int]$PollTimeoutSeconds = 60
)

$ErrorActionPreference = 'Stop'
$script:token = $null
$script:staffToken = $null
$script:work = Join-Path $env:TEMP 'nail-verify-measure'
New-Item -ItemType Directory -Force -Path $script:work | Out-Null

function Say([string]$message, [string]$color = 'Gray') { Write-Host $message -ForegroundColor $color }
function Step([string]$message) { Write-Host "`n=== $message ===" -ForegroundColor Cyan }
function Fail([string]$message) { throw $message }
function Assert-True($condition, [string]$message) { if (-not $condition) { Fail "断言失败：$message" } }

# 轮询到终态；后端 500ms 轮询一次，1s 间隔足够且不至于把日志刷爆
function Wait-Measure([string]$taskId) {
  $deadline = (Get-Date).AddSeconds($PollTimeoutSeconds)
  while ((Get-Date) -lt $deadline) {
    $view = Invoke-Nail -Path "/open/nail/tryon/measure/$taskId" -Method 'GET'
    if ($view.status -eq 'DONE' -or $view.status -eq 'FAILED_FINAL') {
      Assert-True ($view.status -eq 'DONE') "测量任务终态失败：$($view.status) $($view.message)"
      return $view
    }
    Start-Sleep -Seconds 1
  }
  Fail "测量任务 $taskId 在 $PollTimeoutSeconds 秒内没有终态"
}

# 与前端 src/measure/nails.ts 同一口径：沿"散布更大的那一轴"排序（平手取 x），
# 左手按该轴递减、右手递增；取前五枚配五指。
function Spread($nails, [int]$axis) {
  if (@($nails).Count -lt 2) { return 0 }
  $values = @($nails | ForEach-Object { $_.box[$axis] })
  return (($values | Measure-Object -Maximum).Maximum - ($values | Measure-Object -Minimum).Minimum)
}

function Suggest($result, [string]$side) {
  $ascending = $side -eq 'RIGHT'
  $axis = if ((Spread $result.nails 0) -ge (Spread $result.nails 1)) { 0 } else { 1 }
  $ordered = @($result.nails | Sort-Object -Property @{ Expression = { $_.box[$axis] }; Descending = (-not $ascending) })
  $fingers = if ($ascending) {
    @('RIGHT_THUMB', 'RIGHT_INDEX', 'RIGHT_MIDDLE', 'RIGHT_RING', 'RIGHT_LITTLE')
  } else {
    @('LEFT_THUMB', 'LEFT_INDEX', 'LEFT_MIDDLE', 'LEFT_RING', 'LEFT_LITTLE')
  }
  $sizes = @()
  for ($i = 0; $i -lt [math]::Min(5, $ordered.Count); $i++) {
    $nail = $ordered[$i]
    $sizes += [pscustomobject]@{
      finger   = $fingers[$i]
      widthMm  = [math]::Round($nail.widthMm, 2)
      lengthMm = [math]::Round($nail.lengthMm, 2)
    }
  }
  return $sizes
}

# PowerShell 5.1 会把内联 JSON 的引号吃掉，一律写临时文件再 --data-binary "@file"
function Write-Body([string]$name, $payload) {
  $bodyPath = Join-Path $script:work "$name.json"
  ($payload | ConvertTo-Json -Depth 8 -Compress) | Set-Content -Path $bodyPath -Encoding ascii
  return $bodyPath
}

# 消费者接口统一入口：带 X-Request-Id（幂等键）与 X-Nail-Token（会话），失败即断言
# 坑：局部变量不要叫 $raw —— PowerShell 变量名大小写不敏感，$raw 会直接写到 [switch] 参数上，
# 报错是 "Cannot convert ... to type SwitchParameter"，看不出跟参数重名有关。
function Invoke-Nail {
  param(
    [string]$Method = 'POST',
    [Parameter(Mandatory = $true)][string]$Path,
    [string]$BodyPath,
    [string]$UploadFile,
    [switch]$AsFile,
    [int]$Retries = 2
  )
  $curlArgs = @('--silent', '--show-error', '--request', $Method, "$BaseUrl$Path",
    '--header', "X-Request-Id: $([guid]::NewGuid().ToString())")
  if ($script:token) { $curlArgs += @('--header', "X-Nail-Token: $($script:token)") }
  if ($BodyPath) { $curlArgs += @('--header', 'Content-Type: application/json', '--data-binary', "@$BodyPath") }
  if ($UploadFile) { $curlArgs += @('--form', "file=@$UploadFile;type=image/jpeg") }
  if ($AsFile) {
    $outFile = Join-Path $script:work 'raw.bin'
    $curlArgs += @('--output', $outFile)
    & curl.exe @curlArgs | Out-Null
    return $outFile
  }
  for ($attempt = 0; ; $attempt++) {
    $response = (& curl.exe @curlArgs) -join ''
    if (-not $response) { Fail "接口无响应：$Method $Path" }
    $envelope = $response | ConvertFrom-Json
    if ($envelope.code -eq 200) { return $envelope.data }
    # 限流（@RateLimiter：创建 10 次/分钟/IP）不是业务失败，等一个窗口再试，
    # 免得脚本因为"自己跑太快"被判失败。
    if ($response -match '访问过于频繁|RATE_LIMIT' -and $attempt -lt $Retries) {
      Say "  触发限流（$Path），等待 65s 后重试（第 $($attempt + 1) 次）…" 'Yellow'
      Start-Sleep -Seconds 65
      continue
    }
    Fail "接口失败 $Method $Path → $($envelope.code) $($envelope.message)（$($envelope.data.errorCode)）"
  }
}

# 技师/门店接口统一入口：satoken 认证（Authorization + clientid），同样带 X-Request-Id
function Invoke-Staff {
  param(
    [string]$Method = 'POST',
    [Parameter(Mandatory = $true)][string]$Path,
    [string]$BodyPath,
    [string]$UploadFile,
    [switch]$AsFile
  )
  if (-not $script:staffToken) { Fail '还没有门店会话（先调用一次 Connect-Staff）' }
  $curlArgs = @('--silent', '--show-error', '--request', $Method, "$BaseUrl$Path",
    '--header', "Authorization: Bearer $($script:staffToken)",
    '--header', "clientid: $StaffClientId",
    '--header', "X-Request-Id: $([guid]::NewGuid().ToString())")
  if ($BodyPath) { $curlArgs += @('--header', 'Content-Type: application/json', '--data-binary', "@$BodyPath") }
  if ($UploadFile) { $curlArgs += @('--form', "file=@$UploadFile;type=image/jpeg") }
  if ($AsFile) {
    $outFile = Join-Path $script:work 'staff.bin'
    $curlArgs += @('--output', $outFile)
    & curl.exe @curlArgs | Out-Null
    return $outFile
  }
  $response = (& curl.exe @curlArgs) -join ''
  if (-not $response) { Fail "接口无响应：$Method $Path" }
  $envelope = $response | ConvertFrom-Json
  if ($envelope.code -ne 200) { Fail "门店接口失败 $Method $Path → $($envelope.code) $($envelope.msg)" }
  return $envelope.data
}

# 用演示门店账号换 satoken（token 缓存在 %TEMP%，避免每次跑都打登录接口）
function Connect-Staff {
  $cache = Join-Path $script:work 'staff-token.txt'
  if (Test-Path $cache) {
    $script:staffToken = (Get-Content $cache -Raw).Trim()
    try { Invoke-Staff -Path '/system/user/getInfo' -Method 'GET' | Out-Null; return } catch { $script:staffToken = $null }
  }
  $body = Write-Body 'staff-login' @{
    clientId = $StaffClientId; grantType = 'password'
    username = $StaffUser; password = $StaffPassword; tenantId = $StaffTenant }
  $response = (& curl.exe @('--silent', '--request', 'POST', "$BaseUrl/auth/login",
    '--header', 'Content-Type: application/json', '--data-binary', "@$body")) -join ''
  $envelope = $response | ConvertFrom-Json
  if ($envelope.code -ne 200) { Fail "门店账号登录失败：$($envelope.msg)（演示账号见 seed-demo-data.sql）" }
  $script:staffToken = $envelope.data.access_token
  Set-Content -Path $cache -Value $script:staffToken -Encoding ascii
}

# ── 1. 消费者会话（优先复用缓存 token；短信同一手机号限 1 条/分钟、5 条/小时）──
Step '1/12 消费者会话（缓存复用 / 短信登录）'
$tokenFile = Join-Path $script:work 'token.txt'
if (Test-Path $tokenFile) { $script:token = (Get-Content $tokenFile -Raw).Trim() }
$me = $null
if ($script:token) {
  try { $me = Invoke-Nail -Path '/open/nail/me' -Method 'GET' } catch { $script:token = $null }
}
if ($me) {
  Say "  复用缓存会话：consumerId=$($me.consumerId) $($me.displayName)"
}
else {
  $agreements = Invoke-Nail -Path '/open/nail/agreements/current' -Method 'GET'
  $handAgreement = $agreements | Where-Object { $_.type -eq 'HAND_PHOTO' } | Select-Object -First 1
  Assert-True $handAgreement '当前没有生效的 HAND_PHOTO 协议'
  Say "  照片处理协议：$($handAgreement.title) v$($handAgreement.version)（id=$($handAgreement.id)）"

  $send = Invoke-Nail -Path '/open/nail/auth/sms/send' -BodyPath (Write-Body 'send' @{ siteKey = $SiteKey; phone = $Phone })
  Assert-True $send.devCode 'dev 回显通道没返回验证码（NAIL_CONSUMER_SMS_DEV_ECHO_CODE 需为 true）'
  $login = Invoke-Nail -Path '/open/nail/auth/sms/login' -BodyPath (Write-Body 'login' @{ siteKey = $SiteKey; phone = $Phone; code = $send.devCode })
  $script:token = $login.token
  Assert-True $script:token '登录未返回会话 token'
  Set-Content -Path $tokenFile -Value $script:token -Encoding ascii
  Say "  consumerId=$($login.consumerId) expiresIn=$($login.expiresIn)s（token 已缓存，后续运行直接复用）"
}

# ── 2. 档案与照片处理同意（可重复执行：已有档案就复用）────────────────────
Step '2/12 手部档案（同意 → 建档 / 取当前档案）'
$profile = $null
try { $profile = Invoke-Nail -Path '/open/nail/hand-profiles/current' -Method 'GET' } catch { $profile = $null }
if (-not $profile) {
  try { $profile = Invoke-Nail -Path '/open/nail/hand-profiles' -BodyPath (Write-Body 'profile' @{}) }
  catch {
    if ($_ -match 'CONSENT') {
      $agreements = Invoke-Nail -Path '/open/nail/agreements/current' -Method 'GET'
      $handAgreement = $agreements | Where-Object { $_.type -eq 'HAND_PHOTO' } | Select-Object -First 1
      Assert-True $handAgreement '当前没有生效的 HAND_PHOTO 协议'
      Invoke-Nail -Path '/open/nail/consents' -BodyPath (Write-Body 'consent' @{ type = 'HAND_PHOTO'; agreementId = [int64]$handAgreement.id }) | Out-Null
      Say "  已单独同意手部照片处理协议（$($handAgreement.version)）"
      $profile = Invoke-Nail -Path '/open/nail/hand-profiles' -BodyPath (Write-Body 'profile' @{})
    }
    else { throw }
  }
}
$profileId = $profile.id
# 档案只有这几个状态允许改照片/写尺寸（与前端 EDITABLE、后端状态机同口径）。
# 上一轮把档案提交复核（SUBMITTED）之后，再跑本脚本就不能重复上传了——这不是脚本失败，
# 是状态机在把关，所以下面按"档案可写 / 复核中"两条路走：复核中只验证测量链本身。
# 上一轮若停在"等消费者确认"，先把这个候选版本确认掉：AWAITING_CONFIRMATION 既不能改照片也回不到
# SUBMITTED，脚本重跑会直接卡在 9/12 的起点断言上。确认后档案变 CONFIRMED，属可写状态，可再走整轮。
if ($profile.status -eq 'AWAITING_CONFIRMATION') {
  Assert-True $profile.candidateVersionId 'AWAITING_CONFIRMATION 状态却没有候选版本'
  Invoke-Nail -Path "/open/nail/hand-profile-versions/$($profile.candidateVersionId)/confirm" `
    -BodyPath (Write-Body 'version-confirm-stale' @{ version = $profile.version }) | Out-Null
  $profile = Invoke-Nail -Path '/open/nail/hand-profiles/current' -Method 'GET'
  Say "  收尾上一轮遗留的待确认候选版本 → status=$($profile.status)"
}
$editable = $profile.status -in @('DRAFT', 'RETAKE_PHOTO', 'REMEASURE', 'CONFIRMED')
Say "  profileId=$profileId version=$($profile.version) status=$($profile.status)（$(if ($editable) { '档案可写' } else { '复核中：跳过上传/写尺寸，只验测量链' })）"

# ── 3. 上传真实照片（走 MinIO）──────────────────────────────────────────
Step '3/12 上传真实照片（走 MinIO）'
if ($editable) {
  foreach ($item in @(@{ side = 'LEFT'; file = $LeftPhoto }, @{ side = 'RIGHT'; file = $RightPhoto })) {
    Assert-True (Test-Path $item.file) "源照片不存在：$($item.file)"
    $profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/photos?side=$($item.side)&version=$($profile.version)" -UploadFile $item.file
    $photo = $profile.photos | Where-Object { $_.side -eq $item.side } | Select-Object -First 1
    Say "  $($item.side) ← $(Split-Path $item.file -Leaf)：photoId=$($photo.id) $($photo.width)x$($photo.height) bytes=$($photo.bytes) hint=$($photo.qualityHint)"
  }
}
else {
  foreach ($side in @('LEFT', 'RIGHT')) {
    Assert-True ($profile.photos | Where-Object { $_.side -eq $side }) "$side 没有可用照片，无法验证测量链"
  }
  Say "  复用上一轮已入库的两张照片（档案 $($profile.status)，按状态机不允许再改）"
}

# ── 4/5/6. 一侧一轮：形状 → 毫米 → 确认 ────────────────────────────────
$measured = @{}
foreach ($side in @('LEFT', 'RIGHT')) {
  $photo = $profile.photos | Where-Object { $_.side -eq $side } | Select-Object -First 1
  Assert-True $photo "$side 没有照片"

  Step "4/12 $side · HIGH_PRECISION（无标定：只给形状，毫米必须为 null）"
  $shape = Invoke-Nail -Path '/open/nail/tryon/measure' -BodyPath (Write-Body "measure-$side-shape" @{
      photoId = [int64]$photo.id; mode = 'HIGH_PRECISION'; calibration = $null })
  Assert-True ($shape.mode -eq 'HIGH_PRECISION') "模式回显不一致：$($shape.mode)"
  $shapeView = Wait-Measure $shape.taskId
  $shapeResult = $shapeView.resultJson | ConvertFrom-Json
  Assert-True $shapeResult.needsCalibration '未标定的结果必须标 needsCalibration=true'
  Assert-True ($null -eq $shapeResult.pixelsPerMm) '未标定时后端不得给出 pixelsPerMm'
  Assert-True (@($shapeResult.nails | Where-Object { $null -ne $_.widthMm }).Count -eq 0) '未标定时不得给出毫米'
  Assert-True ($shapeResult.imageWidth -eq $photo.width -and $shapeResult.imageHeight -eq $photo.height) '结果里的原图尺寸与照片不一致'
  Say ("  检出 {0} 枚，score={1}，flags={2}" -f @($shapeResult.nails).Count,
    (($shapeResult.nails | ForEach-Object { $_.score }) -join ','), ($shapeResult.flags -join ','))

  Step "5/12 $side · MANUAL（带标定线：mm = px / pixelsPerMM）"
  # 标定线取照片宽度的 70%，knownMm 由参数给出；只为对拍换算链路，不代表真实参照物
  $x1 = [math]::Round($photo.width * 0.15); $x2 = [math]::Round($photo.width * 0.85)
  $y = [math]::Round($photo.height * 0.1)
  $manual = Invoke-Nail -Path '/open/nail/tryon/measure' -BodyPath (Write-Body "measure-$side-manual" @{
      photoId = [int64]$photo.id; mode = 'MANUAL'
      calibration = @{ x1 = $x1; y1 = $y; x2 = $x2; y2 = $y; knownMm = $KnownMm } })
  $view = Wait-Measure $manual.taskId
  $result = $view.resultJson | ConvertFrom-Json
  $expectPpm = ($x2 - $x1) / $KnownMm
  Assert-True ($null -ne $result.pixelsPerMm) 'MANUAL 模式必须给出 pixelsPerMm'
  Assert-True ([math]::Abs($result.pixelsPerMm - $expectPpm) -lt 1e-6) "pixelsPerMm=$($result.pixelsPerMm) 与预期 $expectPpm 不一致"
  Assert-True (-not $result.needsCalibration) 'MANUAL 模式不该再要求标定'
  foreach ($nail in $result.nails) {
    $expectWidth = [math]::Round($nail.widthPx / $result.pixelsPerMm, 2)
    $expectLength = [math]::Round($nail.lengthPx / $result.pixelsPerMm, 2)
    Assert-True ([math]::Abs($nail.widthMm - $expectWidth) -lt 0.011) "第 $($nail.index) 枚 widthMm=$($nail.widthMm) ≠ px/ppm=$expectWidth"
    Assert-True ([math]::Abs($nail.lengthMm - $expectLength) -lt 0.011) "第 $($nail.index) 枚 lengthMm=$($nail.lengthMm) ≠ px/ppm=$expectLength"
  }
  Say ("  pixelsPerMm={0:N4} 检出 {1} 枚：{2}" -f $result.pixelsPerMm, @($result.nails).Count,
    (($result.nails | ForEach-Object { "$($_.widthPx)px→$($_.widthMm)mm" }) -join '  '))
  Say "  flags=$($result.flags -join ',')"
  $measured[$side] = $result

  Step "6/12 $side · 确认 + 重放幂等"
  $sizes = @(Suggest $result $side)
  $confirmBody = Write-Body "confirm-$side" @{ taskId = $manual.taskId; sizes = $sizes }
  $confirmed = Invoke-Nail -Path '/open/nail/tryon/measure/confirm' -BodyPath $confirmBody
  Assert-True ($confirmed.confirmedAt) '确认后必须有 confirmedAt'
  $replay = Invoke-Nail -Path '/open/nail/tryon/measure/confirm' -BodyPath $confirmBody
  Assert-True ($replay.confirmedAt -eq $confirmed.confirmedAt) "重放的 confirmedAt 不一致：$($replay.confirmedAt) ≠ $($confirmed.confirmedAt)"
  Say "  已确认 $($sizes.Count) 指，confirmedAt=$($confirmed.confirmedAt)（重放同值）"
}

# ── 7. 写入十指测量 ────────────────────────────────────────────────────
Step '7/12 写入十指测量（LEFT + RIGHT 各 5 指）'
$tenFingers = @(Suggest $measured['LEFT'] 'LEFT') + @(Suggest $measured['RIGHT'] 'RIGHT')
Assert-True ($tenFingers.Count -eq 10) "十指表需要 10 指，实得 $($tenFingers.Count)（一侧检出不足 5 枚时请换角度重拍）"
if (-not $editable) {
  Say "  档案已 $($profile.status)：这一轮复用库里已有的十指与照片，只验复核与确认段" 'Yellow'
}
else {
  $saved = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/measurements" -BodyPath (Write-Body 'sizes' @{
      version = $profile.version; source = 'KIT'; sizes = $tenFingers })
  $profile = $saved
  Assert-True ($saved.sizes.Count -eq 10) "档案里应有 10 指尺寸，实得 $($saved.sizes.Count)"
  $saved.sizes | ForEach-Object { Say ("  {0,-14} {1,5}mm × {2,5}mm" -f $_.finger, $_.widthMm, $_.lengthMm) }

  # ── 8. 提交复核 ──────────────────────────────────────────────────────
  Step '8/12 提交复核'
  $profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/submit" -BodyPath (Write-Body 'submit' @{ version = $saved.version })
  Assert-True ($profile.status -eq 'SUBMITTED') "提交后状态应为 SUBMITTED，实得 $($profile.status)"
  Say "  status=$($profile.status) version=$($profile.version)"
}

# ── 9. 技师复核（第一轮：判重拍）────────────────────────────────────────
# 这一段以前完全没验过：消费端一直显示"等待门店复核"，而门店侧能不能真的看到照片、
# 能不能把档案打回重拍、消费者确认候选版本后状态能不能闭环，都只有服务层单测
# （HandProfileMySqlTest）覆盖，没走过真实 HTTP + satoken 会话。
Step '9/12 技师复核（第一轮：判重拍）'
Connect-Staff
Assert-True ($profile.status -eq 'SUBMITTED') "复核起点应是 SUBMITTED，实得 $($profile.status)"
$queue = Invoke-Staff -Path '/nail/hand-profiles/review-queue' -Method 'GET'
Assert-True (@($queue | Where-Object { $_.id -eq $profileId }).Count -eq 1) "复核队列里应有本档案（共 $($queue.Count) 条）"
Say "  复核队列 $($queue.Count) 条，含本档案（version=$($profile.version)）"
$review = Invoke-Staff -Path "/nail/hand-profiles/$profileId" -Method 'GET'
Assert-True ($review.status -eq 'SUBMITTED') "门店侧读到的状态应为 SUBMITTED，实得 $($review.status)"
$leftPhotoId = ($profile.photos | Where-Object { $_.side -eq 'LEFT' } | Select-Object -First 1).id
$staffBytes = Invoke-Staff -Path "/nail/hand-profiles/photos/$leftPhotoId" -Method 'GET' -AsFile
$staffLength = (Get-Item $staffBytes).Length
Assert-True ($staffLength -gt 1000) "门店侧读照片应拿到真实 JPEG，实得 $staffLength 字节"
Say "  门店侧读到照片 $leftPhotoId → $staffLength bytes（复核要能看见照片，否则只是走过场）"
$retake = Invoke-Staff -Path "/nail/hand-profiles/$profileId/calibrations" -BodyPath (Write-Body 'review-retake' @{
    version = $profile.version; measurementId = [int64]$profile.measurementId
    result = 'RETAKE_PHOTO'; notes = '脚本验证：判重拍' })
Assert-True ($retake.status -eq 'RETAKE_PHOTO') "判重拍后状态应为 RETAKE_PHOTO，实得 $($retake.status)"
Assert-True ($null -eq $retake.candidateVersionId) '判重拍不该产生候选版本'
$profile = $retake
Say "  status=$($profile.status)（候选版本为空）"

# ── 10. 消费者按意见重传照片并再次提交 ──────────────────────────────────
Step '10/12 消费者重传照片 + 再次提交'
$profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/photos?side=LEFT&version=$($profile.version)" -UploadFile $LeftPhoto
Assert-True ($profile.photos.Count -ge 2) '重传后档案里应仍有两侧照片'
$profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/measurements" -BodyPath (Write-Body 'sizes-again' @{
    version = $profile.version; source = 'KIT'; sizes = $tenFingers })
$profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/submit" -BodyPath (Write-Body 'submit-again' @{ version = $profile.version })
Assert-True ($profile.status -eq 'SUBMITTED') "再次提交后应为 SUBMITTED，实得 $($profile.status)"
Say "  重传 LEFT 并再次提交 → status=$($profile.status) version=$($profile.version)"

# ── 11. 技师复核（第二轮：判通过）+ 消费者确认 ─────────────────────────
Step '11/12 技师复核（判通过）→ 消费者确认候选版本'
$pass = Invoke-Staff -Path "/nail/hand-profiles/$profileId/calibrations" -BodyPath (Write-Body 'review-pass' @{
    version = $profile.version; measurementId = [int64]$profile.measurementId
    result = 'PASS'; notes = '脚本验证：尺寸与照片核验通过' })
Assert-True ($pass.status -eq 'AWAITING_CONFIRMATION') "判通过后应 AWAITING_CONFIRMATION，实得 $($pass.status)"
Assert-True ($pass.candidateVersionId) '判通过必须产生候选版本'
$profile = $pass
Say "  status=$($profile.status) candidateVersionId=$($profile.candidateVersionId)"

# VersionView 的字段是 revision / snapshotHash（哈希在版本上，不在快照里）——别按直觉猜字段名
$candidate = Invoke-Nail -Path "/open/nail/hand-profile-versions/$($profile.candidateVersionId)" -Method 'GET'
Assert-True ($candidate.snapshot.sizes.Count -eq 10) '候选版本快照应含 10 指尺寸'
Assert-True $candidate.snapshotHash '候选版本应有快照哈希（确认时后端会先校验）'
Assert-True ($candidate.confirmed -eq $false) '确认前候选版本不该是 confirmed'
Say "  候选版本 rev$($candidate.revision) 快照 10 指 + hash $($candidate.snapshotHash.Substring(0, 12))…"
$confirmed = Invoke-Nail -Path "/open/nail/hand-profile-versions/$($profile.candidateVersionId)/confirm" -BodyPath (Write-Body 'version-confirm' @{ version = $profile.version })
Assert-True ($confirmed.confirmed) '确认后该版本应为 confirmed 状态'
$current = Invoke-Nail -Path '/open/nail/hand-profiles/current' -Method 'GET'
Assert-True ($current.status -eq 'CONFIRMED') "档案最终状态应为 CONFIRMED，实得 $($current.status)"
Assert-True ("$($current.confirmedVersionId)" -eq "$($profile.candidateVersionId)") '档案的已确认版本应指向刚确认的候选版本'
$profile = $current
Say "  status=$($profile.status) confirmedVersionId=$($profile.confirmedVersionId) —— 复核闭环接通"

# ── 12. 对象存储读路径 ─────────────────────────────────────────────────
Step '12/13 取回照片字节（验 MinIO 读路径）'
$stored = $profile.photos | Where-Object { $_.side -eq 'LEFT' } | Select-Object -First 1
$bytesPath = Invoke-Nail -Path "/open/nail/hand-photos/$($stored.id)" -Method 'GET' -AsFile
$length = (Get-Item $bytesPath).Length
Assert-True ($length -eq $stored.bytes) "取回字节数 $length ≠ 入库字节数 $($stored.bytes)"
Say "  $($stored.id) → $length bytes（与入库一致）"

# ── 13. 删除 + 重传照片（前端"重拍"路径；此前只有服务层单测覆盖 HTTP 未走过）──
# 断言两点：删除后该侧照片不再出现在档案里（读路径随之失效）、重传后照片与字节数一致。
# 结束时把该侧补回来，保证脚本重跑（含"档案不可写"分支）不因缺照片而失败。
Step '13/13 删除照片 → 重传（前端重拍走的就是这两个接口）'
$profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/photos/RIGHT" -Method 'DELETE' `
  -BodyPath (Write-Body 'photo-delete' @{ version = $profile.version })
Assert-True (-not ($profile.photos | Where-Object { $_.side -eq 'RIGHT' })) '删除后档案里不该再有 RIGHT 照片'
$gone = $profile.photos | Where-Object { $_.side -eq 'LEFT' } | Select-Object -First 1
Assert-True $gone '删除一侧不该影响另一侧照片'
Say "  RIGHT 已删除（档案 version=$($profile.version)，LEFT 不受影响）"
$profile = Invoke-Nail -Path "/open/nail/hand-profiles/$profileId/photos?side=RIGHT&version=$($profile.version)" -UploadFile $RightPhoto
$restored = $profile.photos | Where-Object { $_.side -eq 'RIGHT' } | Select-Object -First 1
Assert-True ($restored.bytes -gt 1000) "重传后 RIGHT 照片应有真实字节，实得 $($restored.bytes)"
$restoredPath = Invoke-Nail -Path "/open/nail/hand-photos/$($restored.id)" -Method 'GET' -AsFile
Assert-True ((Get-Item $restoredPath).Length -eq $restored.bytes) '重传后取回字节数与入库不一致'
Say "  重传 RIGHT ← $(Split-Path $RightPhoto -Leaf)：photoId=$($restored.id) bytes=$($restored.bytes)（读回一致）"

Say "`n全部通过：消费者链 + 门店复核链在真实环境（HTTP + satoken + 对象存储 + RF-DETR-Seg + MySQL）跑通。" 'Green'
Say '注意：本脚本只验契约与换算链路，绝对精度需 M0 闸门（含 8/12/16/20mm 参照物的真实照片）。' 'Yellow'