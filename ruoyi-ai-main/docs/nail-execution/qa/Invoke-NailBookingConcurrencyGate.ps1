[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$MySqlPath,
    [string]$DatabaseHost = '127.0.0.1',
    [ValidateRange(1, 65535)]
    [int]$DatabasePort = 3306,
    [string]$DatabaseName = 'ruoyi-ai',
    [string]$DatabaseUser = 'root',
    [string]$DatabasePassword = $env:NAIL_TEST_DB_PASSWORD,
    [ValidateRange(1, 100)]
    [int]$Capacity = 7,
    [ValidateRange(100, 1000)]
    [int]$ConcurrentRequests = 100
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($DatabasePassword)) {
    throw 'Set NAIL_TEST_DB_PASSWORD or pass -DatabasePassword.'
}
if ($DatabaseName -notmatch '^[A-Za-z0-9_-]+$') {
    throw 'DatabaseName contains unsupported characters.'
}
if ($DatabaseUser -notmatch '^[A-Za-z0-9_.@-]+$') {
    throw 'DatabaseUser contains unsupported characters.'
}

$resolvedMySqlPath = (Resolve-Path -LiteralPath $MySqlPath).Path
$tenantId = 'p0gate-' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$slotId = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() * 1000 + (Get-Random -Minimum 1 -Maximum 999)
$startTime = (Get-Date).AddHours(4).ToString('yyyy-MM-dd HH:mm:ss')
$endTime = (Get-Date).AddHours(5).ToString('yyyy-MM-dd HH:mm:ss')
$requestId = 'slot-' + [guid]::NewGuid().ToString('N')
$previousMySqlPassword = $env:MYSQL_PWD
$inserted = $false

function Invoke-GateMySql {
    param([Parameter(Mandatory = $true)][string]$Sql)

    $arguments = @(
        "--host=$DatabaseHost"
        "--port=$DatabasePort"
        "--user=$DatabaseUser"
        "--database=$DatabaseName"
        '--batch'
        '--skip-column-names'
        '--silent'
        "--execute=$Sql"
    )
    $output = & $resolvedMySqlPath @arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "mysql exited with code $LASTEXITCODE`: $($output -join [Environment]::NewLine)"
    }
    return @($output)
}

try {
    $env:MYSQL_PWD = $DatabasePassword
    $insertSql = @"
INSERT INTO nail_schedule_slot
    (id, tenant_id, request_id, request_hash, technician_id, start_time, end_time,
     capacity, booked_count, status, del_flag, create_time, update_time)
VALUES
    ($slotId, '$tenantId', '$requestId', '', 1, '$startTime', '$endTime',
     $Capacity, 0, 'OPEN', '0', NOW(), NOW());
"@
    Invoke-GateMySql -Sql $insertSql | Out-Null
    $inserted = $true

    $attempts = 1..$ConcurrentRequests | ForEach-Object -Parallel {
        $sql = @"
UPDATE nail_schedule_slot
SET booked_count = booked_count + 1, update_time = NOW()
WHERE id = $using:slotId
  AND tenant_id = '$using:tenantId'
  AND del_flag = '0'
  AND status = 'OPEN'
  AND start_time > NOW()
  AND booked_count < capacity;
SELECT ROW_COUNT();
"@
        $arguments = @(
            "--host=$using:DatabaseHost"
            "--port=$using:DatabasePort"
            "--user=$using:DatabaseUser"
            "--database=$using:DatabaseName"
            '--batch'
            '--skip-column-names'
            '--silent'
            "--execute=$sql"
        )
        $output = & $using:resolvedMySqlPath @arguments 2>&1
        [pscustomobject]@{
            ExitCode = $LASTEXITCODE
            Output = @($output)
        }
    } -ThrottleLimit $ConcurrentRequests

    $failedProcesses = @($attempts | Where-Object ExitCode -ne 0)
    if ($failedProcesses.Count -gt 0) {
        throw "$($failedProcesses.Count) concurrent mysql processes failed."
    }

    $successfulUpdates = @($attempts | Where-Object {
        [int]($_.Output | Select-Object -Last 1) -eq 1
    }).Count
    $finalBookedCount = [int](Invoke-GateMySql -Sql (
        "SELECT booked_count FROM nail_schedule_slot WHERE id = $slotId AND tenant_id = '$tenantId';"
    ) | Select-Object -Last 1)

    $passed = $successfulUpdates -eq $Capacity -and $finalBookedCount -eq $Capacity
    [pscustomobject]@{
        Gate = 'booking-capacity-100-concurrent'
        Passed = $passed
        ConcurrentRequests = $ConcurrentRequests
        Capacity = $Capacity
        SuccessfulUpdates = $successfulUpdates
        RejectedUpdates = $ConcurrentRequests - $successfulUpdates
        FinalBookedCount = $finalBookedCount
        TenantIsolationKey = $tenantId
    } | ConvertTo-Json

    if (-not $passed) {
        throw 'Booking concurrency gate failed: capacity invariant was violated.'
    }
} finally {
    if ($inserted) {
        Invoke-GateMySql -Sql (
            "DELETE FROM nail_schedule_slot WHERE id = $slotId AND tenant_id = '$tenantId';"
        ) | Out-Null
    }
    $env:MYSQL_PWD = $previousMySqlPassword
}
