param([int]$Port = 8091, [string]$Phase = "1")
$base = "http://localhost:$Port/api"
$bodyFile = Join-Path $PSScriptRoot '..\build\test-work\body2.json'
New-Item -ItemType Directory -Force (Split-Path $bodyFile) | Out-Null
function Call($method, $path, $body, [switch]$Quiet) {
    $a = @('-s', '-w', "`n%{http_code}", '-X', $method, "$base$path")
    if ($body) {
        [IO.File]::WriteAllText($bodyFile, $body, (New-Object Text.UTF8Encoding $false))
        $a += @('-H', 'Content-Type: application/json', '--data-binary', "@$bodyFile")
    }
    $out = (& curl.exe @a) -join "`n"
    $i = $out.LastIndexOf("`n")
    $code = $out.Substring($i + 1); $text = $out.Substring(0, $i)
    $show = if ($text.Length -gt 700 -and -not $env:FULL) { $text.Substring(0, 700) + ' ...' } else { $text }
    if (-not $Quiet) { Write-Host "=== $method $path -> HTTP $code"; Write-Host $show }
    try { return ($text | ConvertFrom-Json) } catch { return $null }
}

if ($Phase -eq "1") {
    Write-Output "######## PRACTICE SESSION: wrong answer -> next question -> mistake notebook"
    $s = Call POST '/quiz/start' '{"studentId":"S001","course":"WIX1002","count":3,"mode":"PRACTICE"}'
    $sid = $s.session.sessionId
    $q = Call GET "/quiz/next?studentId=S001&sessionId=$sid"
    $qid = $q.question.questionId
    $r = Call POST '/quiz/submit' ('{"studentId":"S001","questionId":"' + $qid + '","answer":"zzz wrong","confidence":3,"sessionId":"' + $sid + '"}')
    Call POST '/quiz/submit' ('{"studentId":"S001","questionId":"' + $qid + '","answer":"again","confidence":3,"sessionId":"' + $sid + '"}') | Out-Null
    $q2 = Call GET "/quiz/next?studentId=S001&sessionId=$sid"
    Write-Output (">> next question differs from wrong one: " + ($q2.question.questionId -ne $qid) + " (first $qid, next $($q2.question.questionId), difficulty $($q.question.difficulty) -> $($q2.question.difficulty))")
    $m = Call GET '/mistakes?studentId=S001&limit=3'
    Write-Output (">> mistake notebook top entry: " + $m.mistakes[0].questionId + " answer '" + $m.mistakes[0].answer + "'")
    Call POST '/quiz/finish' ('{"studentId":"S001","sessionId":"' + $sid + '"}') | Out-Null
    Call GET '/quiz/history?studentId=S001' | Out-Null

    Write-Output "######## EXAM SIMULATOR (results hidden until finished)"
    $e = Call POST '/quiz/start' '{"studentId":"S001","course":"WIX1002","count":4,"mode":"EXAM","minutes":20}'
    $eid = $e.session.sessionId
    $eq = Call GET "/quiz/next?studentId=S001&sessionId=$eid"
    Call POST '/quiz/submit' ('{"studentId":"S001","questionId":"' + $eq.question.questionId + '","answer":"A","confidence":2,"sessionId":"' + $eid + '"}') | Out-Null
    Call POST '/quiz/submit' ('{"studentId":"S001","questionId":"Q999","answer":"A","confidence":2,"sessionId":"' + $eid + '"}') | Out-Null
    Call GET "/quiz/session?studentId=S001&sessionId=$eid" | Out-Null
    Call GET "/quiz/session?studentId=U2612345&sessionId=$eid" | Out-Null
    Call POST '/quiz/finish' ('{"studentId":"S001","sessionId":"' + $eid + '"}') | Out-Null
    Call POST '/quiz/start' '{"studentId":"S001","course":"WIX1002","count":4,"mode":"EXAM","minutes":0}' | Out-Null
    Call POST '/quiz/start' '{"studentId":"S001","course":"NOPE1000","count":4}' | Out-Null

    Write-Output "######## TRUE/FALSE question + legacy submit without session"
    $tf = Call POST '/questions' '{"userId":"I001","course":"WIX1002","topic":"Loops","prompt":"A for loop can run zero times.","points":5,"difficulty":"EASY","type":"TF","answer":"true"}'
    Call POST '/quiz/submit' ('{"studentId":"S001","questionId":"' + $tf.question.questionId + '","answer":"true","confidence":3}') | Out-Null
    Call POST '/questions' '{"userId":"I001","course":"WIX1002","topic":"Loops","prompt":"x","type":"TF","answer":"maybe"}' | Out-Null

    Write-Output "######## MY NOTES + generate from note (offline fallback expected)"
    $notes = "Arrays store many values of one type. Index starts at 0 and the last index is length - 1. Accessing an index outside the range throws ArrayIndexOutOfBoundsException at run time, so loops must check bounds carefully before reading.`n`nA for loop has three parts: initialisation, condition and update. The condition is checked before every iteration, so a for loop can run zero times. Use a for loop when the number of repetitions is known in advance, such as walking an array.`n`nA do-while loop checks its condition after the body, so it always runs at least once. It is useful for menus that must be shown at least once before the user chooses to exit the program."
    $noteBody = '{"userId":"S001","course":"WIX1002","title":"Week 4 | Arrays and loops","content":' + ($notes | ConvertTo-Json) + '}'
    $n = Call POST '/notes' $noteBody
    $nid = $n.note.noteId
    Call GET '/notes?userId=S001' | Out-Null
    Call GET "/notes/coverage?userId=S001&noteId=$nid" | Out-Null
    Call GET "/notes/coverage?userId=U2612345&noteId=$nid" | Out-Null
    Call POST '/ai/generate-from-note' ('{"userId":"S001","noteId":"' + $nid + '","difficulty":"EASY","type":"TF","count":3}') | Out-Null
    Call POST '/notes' '{"userId":"S001","course":"WIX1002","title":"empty","content":""}' | Out-Null

    Write-Output "######## ANALYTICS: misconceptions, timeline, achievements"
    Call GET '/misconceptions?studentId=S001' | Out-Null
    Call POST '/ai/misconceptions' '{"studentId":"S001"}' | Out-Null
    Call GET '/timeline?studentId=S001&days=3' | Out-Null
    Call GET '/achievements?studentId=S001' | Out-Null

    Write-Output "######## STUDY SPARKS (two students)"
    Call POST '/friends/request' '{"studentId":"S001","friend":"U2612345"}' | Out-Null
    Call POST '/friends/request' '{"studentId":"S001","friend":"U2612345"}' | Out-Null
    Call POST '/friends/request' '{"studentId":"S001","friend":"S001"}' | Out-Null
    $inc = Call GET '/friends?studentId=U2612345'
    $rid = $inc.incoming[0].requestId
    Call POST '/friends/respond' ('{"studentId":"S001","requestId":"' + $rid + '","accept":true}') | Out-Null
    Call POST '/friends/respond' ('{"studentId":"U2612345","requestId":"' + $rid + '","accept":true}') | Out-Null
    Call POST '/study-logs' '{"studentId":"U2612345","course":"AAEA1101","topic":"Double entry","minutes":30,"focus":70}' | Out-Null
    Call GET '/friends?studentId=S001' | Out-Null
    Call POST '/courses' '{"studentId":"U2612345","code":"WIX1002","name":"Fundamentals of Programming","semester":1}' | Out-Null
    Call POST '/quiz/submit' '{"studentId":"U2612345","questionId":"Q001","answer":"A","confidence":3}' | Out-Null
    Call POST '/quiz/submit' '{"studentId":"U2612345","questionId":"Q002","answer":"A","confidence":3}' | Out-Null
    Call GET '/study-buddies?studentId=S001' | Out-Null

    Write-Output "######## FORUM + QUESTION BOUNTY"
    $t = Call POST '/forum/threads' '{"userId":"S001","course":"WIX1002","title":"Why does my loop skip index 0?","body":"for (int i = 1; i <= a.length; i++) crashes","bounty":20}'
    $tid = $t.thread.threadId
    Call POST '/forum/threads' '{"userId":"S001","course":"WIX1002","title":"x","body":"y","bounty":99}' | Out-Null
    $rep = Call POST '/forum/replies' ('{"userId":"U2612345","threadId":"' + $tid + '","body":"Start at 0 and use i < a.length."}')
    $own = Call POST '/forum/replies' ('{"userId":"S001","threadId":"' + $tid + '","body":"Thanks, trying now"}')
    Call POST '/forum/helpful' ('{"userId":"U2612345","threadId":"' + $tid + '","replyId":"' + $rep.reply.replyId + '"}') | Out-Null
    Call POST '/forum/helpful' ('{"userId":"S001","threadId":"' + $tid + '","replyId":"' + $own.reply.replyId + '"}') | Out-Null
    Call POST '/forum/helpful' ('{"userId":"S001","threadId":"' + $tid + '","replyId":"' + $rep.reply.replyId + '"}') | Out-Null
    Call DELETE ("/forum/posts?userId=U2612345&postId=" + $rep.reply.replyId) | Out-Null
    Call DELETE ("/forum/posts?userId=I001&postId=" + $own.reply.replyId) | Out-Null
    Call GET "/forum/thread?userId=S001&threadId=$tid" | Out-Null
    Call GET '/forum/threads?userId=S001&course=WIX1002' | Out-Null
    $d = Call GET '/dashboard?studentId=U2612345'
    Write-Output (">> helper U2612345 helpfulPoints=" + $d.helpfulPoints + " friendCount=" + $d.friendCount)
    $d = Call GET '/dashboard?studentId=S001'
    Write-Output ">> S001 nextStep: $($d.nextStep.text) | quizzesCompleted=$($d.quizzesCompleted) achievements=$($d.achievementsUnlocked)/$($d.achievementsTotal) recurringMistakes=$($d.recurringMistakes)"
}
else {
    Write-Output "######## AFTER RESTART: persisted state"
    Call GET '/quiz/history?studentId=S001' | Out-Null
    Call GET '/mistakes?studentId=S001&limit=3' | Out-Null
    Call GET '/notes?userId=S001' | Out-Null
    Call GET '/friends?studentId=S001' | Out-Null
    Call GET '/forum/threads?userId=U2612345&course=WIX1002' | Out-Null
    Call GET '/dashboard?studentId=S001' | Out-Null
    Call GET '/dashboard?studentId=U2612345' | Out-Null
    Call GET '/achievements?studentId=S001' | Out-Null
    $rep = Call GET '/report?studentId=S001' -Quiet
    Write-Output "=== GET /report (full text)"
    Write-Output $rep.report
}



