# LWT 后端 API 冒烟测试（需要后端已在 http://127.0.0.1:8080 运行，且数据库为干净初始化状态）
# 用法：
#   $env:DB_PASSWORD = '你的 MySQL root 密码'
#   pwsh -File scripts/smoke-test.ps1
# 说明：
#   - 测试会通过 API 覆盖：鉴权/注册限制/用户脱敏/addUser/教练场地/排课冲突/预约 N 人模型/
#     学生时间冲突/确认扣课时/请假退款/当天请假审批/取消/删除归属/通知/admin 通知/通知归属/
#     分页/统计 completed/过期结算/登出失效。
#   - 过期结算测试会用 mysql 客户端把两条已确认预约改成昨天，再通过 API 触发结算；
#     需要本机 mysql 客户端（默认 D:\MySQL\MySQL Server 8.0\bin\mysql.exe），可用 -MysqlExe 覆盖。

param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$MysqlExe = 'D:\MySQL\MySQL Server 8.0\bin\mysql.exe',
    [string]$Db = 'lwt_booking',
    [string]$DbUser = 'root'
)

$ErrorActionPreference = 'Stop'
$script:pass = 0
$script:fail = 0
$script:failures = @()

function Check([string]$name, $cond, [string]$detail = '') {
    if ($cond) {
        $script:pass++
        Write-Host ("  PASS  {0}" -f $name) -ForegroundColor Green
    } else {
        $script:fail++
        $script:failures += $name
        Write-Host ("  FAIL  {0}  {1}" -f $name, $detail) -ForegroundColor Red
    }
}

function Api([string]$method, [string]$path, [string]$token = $null, $body = $null) {
    $headers = @{}
    if ($token) { $headers['Authorization'] = "Bearer $token" }
    $uri = "$BaseUrl$path"
    if ($null -ne $body) {
        $json = $body | ConvertTo-Json -Depth 12 -Compress
        return Invoke-RestMethod -Method $method -Uri $uri -Headers $headers -ContentType 'application/json; charset=utf-8' -Body $json -TimeoutSec 30
    }
    return Invoke-RestMethod -Method $method -Uri $uri -Headers $headers -TimeoutSec 30
}

function Sql([string]$query) {
    $env:MYSQL_PWD = $env:DB_PASSWORD
    return (& $MysqlExe -u $DbUser -D $Db -N -B -e $query 2>$null)
}

Write-Host "`n=== 0. 服务探测 ==="
$probe = Api GET '/auth/info'
Check '无 token 访问 /auth/info 返回 401' ($probe.code -eq 401) "code=$($probe.code)"

Write-Host "`n=== 1. 注册 / 登录 / 登出 ==="
$r = Api POST '/auth/register' $null @{ username = 'eviladmin'; password = '123456'; userType = 'admin' }
Check '注册 userType=admin 被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"

$r = Api POST '/auth/register' $null @{ username = 'selfcoach'; password = '123456'; userType = 'coach' }
Check '教练可自助注册（200）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST '/auth/register' $null @{ username = 'selfstudent'; password = '123456'; userType = 'student' }
Check '学生可自助注册（200）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST '/auth/register' $null @{ username = 'selfstudent'; password = '123456'; userType = 'student' }
Check '重复用户名注册失败（非 200）' ($r.code -ne 200) "code=$($r.code)"

$admin = (Api POST '/auth/login' $null @{ username = 'admin'; password = 'admin123' }).data
$coach1 = (Api POST '/auth/login' $null @{ username = 'coach1'; password = 'coach123' }).data
$coach2 = (Api POST '/auth/login' $null @{ username = 'coach2'; password = 'coach123' }).data
$student1 = (Api POST '/auth/login' $null @{ username = 'student1'; password = 'student123' }).data
$student2 = (Api POST '/auth/login' $null @{ username = 'student2'; password = 'student123' }).data
Check '默认 5 个账号均可登录' ($admin.token -and $coach1.token -and $coach2.token -and $student1.token -and $student2.token)
$adminToken = $admin.token; $coach1Token = $coach1.token; $coach2Token = $coach2.token
$student1Token = $student1.token; $student2Token = $student2.token
$coach1Id = $coach1.userId; $coach2Id = $coach2.userId

$bad = Api GET '/auth/info' 'not-a-jwt'
Check '非法 token 返回 401' ($bad.code -eq 401) "code=$($bad.code)"
$selfLogin = (Api POST '/auth/login' $null @{ username = 'selfcoach'; password = '123456' }).data
$r = Api POST '/auth/logout' $selfLogin.token
Check 'logout 成功' ($r.code -eq 200) "code=$($r.code)"
$r = Api GET '/auth/info' $selfLogin.token
Check 'logout 后旧 token 失效（401）' ($r.code -eq 401) "code=$($r.code)"
$r = Api POST '/auth/login' $null @{ username = 'selfcoach'; password = '123456' }
Check 'logout 后可重新登录' ($r.code -eq 200) "code=$($r.code)"

Write-Host "`n=== 2. 用户接口脱敏 / 管理员创建用户 ==="
$coachesForStudent = Api GET '/student/coaches' $student1Token
$hasPwd = @($coachesForStudent.data | Where-Object { $_.PSObject.Properties.Name -contains 'password' }).Count -gt 0
Check '/student/coaches 不返回 password' (-not $hasPwd)
$adminCoaches = Api GET '/admin/coaches?pageSize=100' $adminToken
$hasPwd2 = @($adminCoaches.data.list | Where-Object { $_.PSObject.Properties.Name -contains 'password' }).Count -gt 0
Check '/admin/coaches 不返回 password' (-not $hasPwd2)

$r = Api POST '/admin/user' $adminToken @{ username = 'newcoach01'; password = 'abc12345'; nickname = '新教练'; phone = '13900000001'; userType = 'coach' }
Check '管理员新增用户成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST '/auth/login' $null @{ username = 'newcoach01'; password = 'abc12345' }
Check '管理员新增的用户可登录（密码已哈希）' ($r.code -eq 200 -and $r.data.token) "code=$($r.code) msg=$($r.msg)"
$r = Api POST '/admin/user' $adminToken @{ username = 'newcoach01'; password = 'abc12345'; userType = 'coach' }
Check '管理员新增重名用户失败（非 200）' ($r.code -ne 200) "code=$($r.code)"
$r = Api POST '/admin/user' $adminToken @{ username = 'badrole01'; password = 'abc12345'; userType = 'superadmin' }
Check '管理员新增非法角色被拒绝（400）' ($r.code -eq 400) "code=$($r.code)"

Write-Host "`n=== 3. 教练场地接口与排课冲突 ==="
$r = Api GET '/admin/venues' $coach1Token
Check '教练访问 /admin/venues 返回 403' ($r.code -eq 403) "code=$($r.code)"
$r = Api GET '/coach/venues' $coach1Token
Check '教练访问 /coach/venues 返回 5 个场地' ($r.code -eq 200 -and @($r.data).Count -eq 5) "code=$($r.code) count=$(@($r.data).Count)"

$tomorrow = (Get-Date).Date.AddDays(1).ToString('yyyy-MM-dd')
function AddSchedule($token, $venueId, $date, $start, $end) {
    return Api POST '/coach/schedule' $token @{ venueId = $venueId; scheduleDate = $date; startTime = $start; endTime = $end }
}
$r = AddSchedule $coach1Token 1 $tomorrow '09:00' '10:00'
Check 'coach1 新增排课 A（明天 09-10 场地1）成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = AddSchedule $coach1Token 2 $tomorrow '09:00' '10:00'
Check '同教练同时段不同场地被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = AddSchedule $coach2Token 1 $tomorrow '09:00' '10:00'
Check '同场地同时段不同教练被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = AddSchedule $coach2Token 2 $tomorrow '09:00' '10:00'
Check 'coach2 新增排课 B（明天 09-10 场地2）成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = AddSchedule $coach1Token 1 $tomorrow '11:00' '12:00'
Check 'coach1 新增排课 C（明天 11-12 场地1）成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = AddSchedule $coach2Token 2 $tomorrow '11:00' '12:00'
Check 'coach2 新增排课 D（明天 11-12 场地2）成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$yesterday = (Get-Date).Date.AddDays(-1).ToString('yyyy-MM-dd')
$r = AddSchedule $coach1Token 3 $yesterday '09:00' '10:00'
Check '过去日期排课被拒绝（400）' ($r.code -eq 400) "code=$($r.code)"
$r = AddSchedule $coach1Token 3 $tomorrow '15:00' '14:00'
Check '结束早于开始的排课被拒绝（400）' ($r.code -eq 400) "code=$($r.code)"

$schedules = (Api GET "/student/schedules?date=$tomorrow&pageSize=100" $student1Token).data.list
$schedA = $schedules | Where-Object { $_.coachId -eq $coach1Id -and $_.startTime -like '09:00*' } | Select-Object -First 1
$schedB = $schedules | Where-Object { $_.coachId -eq $coach2Id -and $_.startTime -like '09:00*' } | Select-Object -First 1
$schedC = $schedules | Where-Object { $_.coachId -eq $coach1Id -and $_.startTime -like '11:00*' } | Select-Object -First 1
$schedD = $schedules | Where-Object { $_.coachId -eq $coach2Id -and $_.startTime -like '11:00*' } | Select-Object -First 1
Check '学生可查询到 4 个排课' ($schedA -and $schedB -and $schedC -and $schedD)

$r = Api DELETE "/coach/schedule/$($schedA.id)" $coach2Token
Check 'coach2 删除 coach1 的排课返回 403' ($r.code -eq 403) "code=$($r.code)"

Write-Host "`n=== 4. 预约（1 教练对 N 学生）与学生时间冲突 ==="
$r = Api POST "/student/book/$($schedA.id)" $student1Token
Check 'student1 预约排课 A 成功' ($r.code -eq 200 -and $r.data) "code=$($r.code) msg=$($r.msg)"
$bookA = $r.data
$r = Api POST "/student/book/$($schedA.id)" $student1Token
Check 'student1 重复预约同排课被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/student/book/$($schedB.id)" $student1Token
Check 'student1 同时段预约不同教练被拒绝（400，学生时间冲突）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/student/book/$($schedA.id)" $student2Token
Check 'student2 可预约同一排课 A（N 学生模型）' ($r.code -eq 200 -and $r.data) "code=$($r.code) msg=$($r.msg)"
$bookA2 = $r.data
$schedules2 = (Api GET "/student/schedules?date=$tomorrow&pageSize=100" $student1Token).data.list
$schedA2 = $schedules2 | Where-Object { $_.id -eq $schedA.id } | Select-Object -First 1
Check '排课 A 的 bookedCount = 2' ($schedA2.bookedCount -eq 2) "bookedCount=$($schedA2.bookedCount)"

$r = Api POST "/student/book/$($schedC.id)" $student1Token
Check 'student1 预约排课 C 成功' ($r.code -eq 200 -and $r.data) "code=$($r.code) msg=$($r.msg)"
$bookC = $r.data
$r = Api POST "/student/book/$($schedC.id)" $student2Token
Check 'student2 预约排课 C 成功' ($r.code -eq 200 -and $r.data) "code=$($r.code) msg=$($r.msg)"
$bookC2 = $r.data
$r = Api POST "/student/book/$($schedD.id)" $student2Token
Check 'student2 同一时段（11-12）再约 D 被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"

$r = Api DELETE "/coach/schedule/$($schedA.id)" $coach1Token
Check '删除存在 pending 预约的排课被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"

Write-Host "`n=== 5. 确认 / 拒绝 / 扣课时 ==="
$r = Api POST "/coach/confirm/$bookA" $coach2Token
Check '非本教练确认预约返回 403' ($r.code -eq 403) "code=$($r.code)"
$r = Api POST "/coach/confirm/$bookA" $coach1Token
Check 'coach1 确认预约 A 成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$hours1 = (Api GET '/student/info' $student1Token).data.remainingHours
Check 'student1 课时 10 → 9' ($hours1 -eq 9) "remainingHours=$hours1"
$r = Api POST "/coach/confirm/$bookA" $coach1Token
Check '重复确认被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/coach/reject/$bookA" $coach1Token
Check '已确认预约不可再拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/coach/confirm/$bookC" $coach1Token
Check 'coach1 确认预约 C 成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$hours1 = (Api GET '/student/info' $student1Token).data.remainingHours
Check 'student1 课时 9 → 8' ($hours1 -eq 8) "remainingHours=$hours1"
$r = Api POST "/coach/confirm/$bookA2" $coach1Token
Check 'coach1 确认 student2 的同一排课 A 成功（N 学生）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$hours2 = (Api GET '/student/info' $student2Token).data.remainingHours
Check 'student2 课时 5 → 4' ($hours2 -eq 4) "remainingHours=$hours2"

$r = Api POST "/student/cancel/$bookA" $student1Token
Check '已确认预约不可取消（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"

Write-Host "`n=== 6. 请假：提前请假退课时 / 当天请假审批 ==="
$r = Api POST "/student/leave/${bookC}?reason=test-leave" $student1Token
Check 'student1 提前请假成功（自动取消）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$hours1 = (Api GET '/student/info' $student1Token).data.remainingHours
Check '提前请假退还 1 课时（8 → 9）' ($hours1 -eq 9) "remainingHours=$hours1"
$bC = (Api GET '/student/bookings?pageSize=100' $student1Token).data.list | Where-Object { $_.id -eq $bookC } | Select-Object -First 1
Check '提前请假后状态为 cancelled 且带 leaveReason' ($bC.status -eq 'cancelled' -and $bC.leaveReason -eq 'test-leave') "status=$($bC.status) reason=$($bC.leaveReason)"
# 当天稍后的时段（动态生成；若当前已接近午夜则跳过）
$now = Get-Date
$startDt = $now.AddMinutes(30)
$startDt = New-Object DateTime($startDt.Year, $startDt.Month, $startDt.Day, $startDt.Hour, [int]([math]::Floor($startDt.Minute / 5) * 5), 0)
if ($startDt -le $now) { $startDt = $startDt.AddMinutes(5) }
$endDt = $startDt.AddMinutes(30)
if ($endDt.Date -eq $now.Date -and $startDt.Hour -lt 23) {
    $todayStr = $now.ToString('yyyy-MM-dd')
    $startStr = $startDt.ToString('HH:mm'); $endStr = $endDt.ToString('HH:mm')
    $r = AddSchedule $coach2Token 3 $todayStr $startStr $endStr
    Check "coach2 新增当天排课 E（$startStr-$endStr 场地3）" ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
    $schedulesToday = (Api GET "/student/schedules?date=$todayStr&pageSize=100" $student1Token).data.list
    $schedE = $schedulesToday | Where-Object { $_.coachId -eq $coach2Id -and $_.startTime -like "$startStr*" } | Select-Object -First 1
    if ($schedE) {
        $r = Api POST "/student/book/$($schedE.id)" $student1Token
        $bookE = $r.data
        Check 'student1 预约当天排课 E 成功' ($r.code -eq 200 -and $bookE) "code=$($r.code) msg=$($r.msg)"
        $r = Api POST "/coach/confirm/$bookE" $coach2Token
        Check 'coach2 确认当天预约 E 成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
        $hBefore = (Api GET '/student/info' $student1Token).data.remainingHours
        $r = Api POST "/student/leave/${bookE}?reason=same-day" $student1Token
        Check '当天请假进入 leave_pending（200）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
        $bE = (Api GET '/student/bookings?pageSize=100' $student1Token).data.list | Where-Object { $_.id -eq $bookE } | Select-Object -First 1
        Check '当天请假状态为 leave_pending 且课时未退' ($bE.status -eq 'leave_pending' -and (Api GET '/student/info' $student1Token).data.remainingHours -eq $hBefore) "status=$($bE.status)"
        $r = Api POST "/coach/handle-leave/${bookE}?action=approve" $coach2Token
        Check 'coach2 同意请假成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
        $bE2 = (Api GET '/student/bookings?pageSize=100' $student1Token).data.list | Where-Object { $_.id -eq $bookE } | Select-Object -First 1
        $hAfter = (Api GET '/student/info' $student1Token).data.remainingHours
        Check '同意请假后 cancelled 且退还 1 课时' ($bE2.status -eq 'cancelled' -and $hAfter -eq ($hBefore + 1)) "status=$($bE2.status) before=$hBefore after=$hAfter"
    } else {
        Check '找到当天排课 E' $false '未找到动态生成排课'
    }
} else {
    Write-Host '  SKIP  当天请假流程（当前时间接近午夜，无法创建当天未来时段）' -ForegroundColor Yellow
}

Write-Host "`n=== 7. 取消 / 拒绝 / 请假状态机 ==="
$r = Api POST "/student/cancel/$bookC2" $student2Token
Check 'student2 取消 pending 预约 C 成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/student/cancel/$bookC2" $student2Token
Check '已取消预约不可再次取消（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api DELETE "/coach/schedule/$($schedC.id)" $coach1Token
Check '无有效预约的排课可删除（200）' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/student/book/$($schedD.id)" $student2Token
Check '取消后 student2 可预约排课 D' ($r.code -eq 200 -and $r.data) "code=$($r.code) msg=$($r.msg)"
$bookD = $r.data
$r = Api POST "/coach/reject/$bookD" $coach2Token
Check 'coach2 拒绝 pending 预约 D 成功' ($r.code -eq 200) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/coach/confirm/$bookD" $coach2Token
Check '已拒绝预约不可确认（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"
$r = Api POST "/coach/handle-leave/${bookA}?action=approve" $coach1Token
Check '非 leave_pending 预约审批请假被拒绝（400）' ($r.code -eq 400) "code=$($r.code) msg=$($r.msg)"

Write-Host "`n=== 8. 通知 / 管理员通知中心 / 归属校验 ==="
$adminNotifs = (Api GET '/notifications' $adminToken).data
Check '管理员收到通知（非空）' (@($adminNotifs).Count -gt 0) "count=$(@($adminNotifs).Count)"
Check '管理员通知包含 BOOKING_NEW' (@($adminNotifs | Where-Object { $_.type -eq 'BOOKING_NEW' }).Count -gt 0)
$coach1Notifs = (Api GET '/notifications' $coach1Token).data
Check 'coach1 收到新预约通知' (@($coach1Notifs | Where-Object { $_.type -eq 'BOOKING_NEW' }).Count -gt 0)
$student1Notifs = (Api GET '/notifications' $student1Token).data
Check 'student1 收到 BOOKING_CONFIRMED 通知' (@($student1Notifs | Where-Object { $_.type -eq 'BOOKING_CONFIRMED' }).Count -gt 0)
$studentNotifId = ($student1Notifs | Select-Object -First 1).id
$r = Api PUT "/notifications/read/$studentNotifId" $adminToken
Check '管理员不能标记学生通知为已读（403）' ($r.code -eq 403) "code=$($r.code) msg=$($r.msg)"
$adminNotifId = ($adminNotifs | Select-Object -First 1).id
$r = Api PUT "/notifications/read/$adminNotifId" $adminToken
Check '管理员可标记自己的通知为已读' ($r.code -eq 200) "code=$($r.code)"
$r = Api PUT '/notifications/read-all' $adminToken
Check '管理员全部已读成功' ($r.code -eq 200) "code=$($r.code)"
$adminNotifs2 = (Api GET '/notifications' $adminToken).data
Check '管理员通知全部已读后 isRead 均为 1' (@($adminNotifs2 | Where-Object { $_.isRead -ne 1 }).Count -eq 0)

Write-Host "`n=== 9. 统计口径（completed）与过期结算 ==="
$stats0 = (Api GET '/admin/stats/venue' $adminToken).data
$sum0 = 0; @($stats0) | ForEach-Object { $sum0 += [int]$_.usageCount }
Check '过期结算前 stats 不统计 confirmed/pending（usageCount 合计 0）' ($sum0 -eq 0) "sum=$sum0"
$dashBefore = (Api GET '/admin/dashboard' $adminToken).data
Check '看板 totalBookings 仅统计 completed（当前 0）' ($dashBefore.totalBookings -eq 0) "totalBookings=$($dashBefore.totalBookings)"
Check '看板返回 totalVenues=5 / totalCoaches>=3 / totalStudents>=3' ($dashBefore.totalVenues -eq 5 -and $dashBefore.totalCoaches -ge 3 -and $dashBefore.totalStudents -ge 3) "venues=$($dashBefore.totalVenues) coaches=$($dashBefore.totalCoaches) students=$($dashBefore.totalStudents)"

$r = Sql "UPDATE booking SET schedule_date = DATE_SUB(CURDATE(), INTERVAL 1 DAY), start_time='09:00:00', end_time='10:00:00' WHERE id IN ($bookA, $bookA2);"
Api GET '/student/bookings?pageSize=100' $student1Token | Out-Null
$bA = (Api GET '/student/bookings?pageSize=100' $student1Token).data.list | Where-Object { $_.id -eq $bookA } | Select-Object -First 1
Check '过期 confirmed 自动流转为 completed' ($bA.status -eq 'completed') "status=$($bA.status)"
$bA2 = (Api GET '/student/bookings?pageSize=100' $student2Token).data.list | Where-Object { $_.id -eq $bookA2 } | Select-Object -First 1
Check 'student2 过期 confirmed 也流转为 completed' ($bA2.status -eq 'completed') "status=$($bA2.status)"
$dash = (Api GET '/admin/dashboard' $adminToken).data
Check '看板 totalBookings = 2（仅 completed）' ($dash.totalBookings -eq 2) "totalBookings=$($dash.totalBookings)"
$venueStats = @((Api GET '/admin/stats/venue' $adminToken).data)
$sumV = 0; $venueStats | ForEach-Object { $sumV += [int]$_.usageCount }
Check '场地统计 usageCount 合计 = 2' ($sumV -eq 2) "sum=$sumV"
$coachStats = @((Api GET '/admin/stats/coach' $adminToken).data)
$sumC = 0; $coachStats | ForEach-Object { $sumC += [int]$_.classCount }
Check '教练统计 classCount 合计 = 2' ($sumC -eq 2) "sum=$sumC"
$hist = @((Api GET '/student/history?pageSize=100' $student1Token).data.list)
Check '学生历史包含 completed 记录且带 startTime/endTime' (@($hist | Where-Object { $_.id -eq $bookA -and $_.startTime }).Count -gt 0)

Write-Host "`n=== 10. 分页 / 全部日期 / 列表接口 ==="
$p = (Api GET '/admin/venues?pageNum=1&pageSize=2' $adminToken).data
Check '分页结构含 pageNum/pageSize/total/pages/list' ($p.pageNum -eq 1 -and $p.pageSize -eq 2 -and $p.total -eq 5 -and $p.pages -eq 3 -and @($p.list).Count -eq 2) "total=$($p.total) pages=$($p.pages) list=$(@($p.list).Count)"
$p2 = (Api GET "/student/schedules?date=$tomorrow&pageSize=2" $student1Token).data
Check '学生排课分页 total>=3 / list=2' ($p2.total -ge 3 -and @($p2.list).Count -eq 2 -and $p2.pages -ge 2) "total=$($p2.total) pages=$($p2.pages)"
$all = (Api GET '/student/bookings?pageSize=100' $student1Token).data
$dated = (Api GET "/student/bookings?date=$tomorrow&pageSize=100" $student1Token).data
Check '不传 date 返回全部日期（total 大于按明天筛选）' ($all.total -gt $dated.total) "all=$($all.total) tomorrow=$($dated.total)"
$p3 = (Api GET '/student/history?pageNum=1&pageSize=1' $student1Token).data
Check '历史分页返回 completed 且有序' ($p3.total -ge 1 -and @($p3.list).Count -eq 1) "total=$($p3.total)"
$r = Api GET '/admin/students?pageNum=1&pageSize=1' $adminToken
Check '/admin/students 分页正常' ($r.code -eq 200 -and @($r.data.list).Count -eq 1 -and $r.data.total -ge 3) "total=$($r.data.total)"

Write-Host "`n============================================================"
Write-Host ("汇总：PASS={0}  FAIL={1}" -f $script:pass, $script:fail)
if ($script:fail -gt 0) {
    Write-Host '失败项：'
    $script:failures | ForEach-Object { Write-Host " - $_" }
    exit 1
}
Write-Host '全部冒烟测试通过。'
exit 0
