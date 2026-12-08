param([int]$Port = 8091)
$base = "http://localhost:$Port/api"
function Call($method, $path, $body) {
    $args = @('-s', '-w', '\nHTTP %{http_code}', '-X', $method, "$base$path")
    if ($body) {
        $file = Join-Path $PSScriptRoot '..\build\test-work\body.json'
        [IO.File]::WriteAllText($file, $body, (New-Object Text.UTF8Encoding $false))
        $args += @('-H', 'Content-Type: application/json', '--data-binary', "@$file")
    }
    $out = & curl.exe @args
    Write-Output "=== $method $path"
    Write-Output (($out -join "`n"))
}
Call GET '/health'
Call POST '/login' '{"userId":"s001"}'
Call POST '/login' '{"userId":"nobody"}'
Call POST '/register' '{"userId":"U2612345","name":"Aisyah Rahman","matric":"U2612345","faculty":"Faculty of Business and Economics","programme":"Bachelor of Accounting","year":2,"semester":1}'
Call POST '/register' '{"userId":"U2612345","name":"Dup"}'
Call POST '/profile' '{"userId":"U2612345","semester":2}'
Call POST '/courses' '{"studentId":"U2612345","code":"AAEA1101","name":"Financial Accounting | Intro","semester":2,"examDate":"2027-01-20"}'
Call POST '/courses' '{"studentId":"U2612345","code":"BAD","name":"x","semester":1,"examDate":"20-01-2027"}'
Call PUT '/courses' '{"studentId":"U2612345","code":"aaea1101","examDate":"2027-01-25"}'
Call GET '/courses?studentId=U2612345'
Call POST '/questions' '{"userId":"U2612345","course":"AAEA1101","topic":"Double entry","prompt":"Debits must equal what?","points":5,"difficulty":"easy","answer":"credits;total credits","explanation":"Every transaction has equal debit and credit entries."}'
Call POST '/questions' '{"userId":"I001","course":"WIX1002","topic":"Arrays","prompt":"Which of these declares an int array?","points":10,"difficulty":"MEDIUM","options":["int a[] = new int[3];","int a = new int[3];","array<int> a;"],"answer":"A"}'
Call POST '/questions' '{"userId":"I001","course":"WIX1002","topic":"Arrays","prompt":"bad","points":10,"options":["x","y"],"answer":"Z"}'
Call GET '/questions?userId=S001&course=WIX1002&topic=Arrays'
Call DELETE '/questions?userId=S001&questionId=Q001'
Call GET '/quiz/next?studentId=S001&course=WIX1002'
Call POST '/quiz/submit' '{"studentId":"S001","questionId":"Q001","answer":"B","confidence":3}'
Call GET '/quiz/next?studentId=S001&course=WIX1002&exclude=Q001&lastQuestionId=Q001&lastCorrect=false'
Call POST '/quiz/submit' '{"studentId":"S001","questionId":"Q004","answer":"Do While.","confidence":1}'
Call POST '/quiz/submit' '{"studentId":"S001","questionId":"Q005","answer":"b","confidence":2}'
Call POST '/quiz/submit' '{"studentId":"S001","questionId":"Q002","answer":"C","confidence":2}'
Call POST '/quiz/submit' '{"studentId":"S001","questionId":"Q003","answer":"","confidence":2}'
Call POST '/quiz/submit' '{"studentId":"U2612345","questionId":"Q013","answer":"Credits","confidence":3}'
Call POST '/study-logs' '{"studentId":"S001","course":"WIX1002","topic":"Arrays","minutes":45,"focus":80}'
Call POST '/study-logs' '{"studentId":"S001","course":"WIX1002","topic":"Arrays","minutes":-5,"focus":80}'
Call GET '/mistakes?studentId=S001'
Call GET '/knowledge-map?studentId=S001'
Call GET '/dashboard?studentId=S001'
Call POST '/ai/explain' '{"studentId":"S001","questionId":"Q001","answer":"B","confidence":3}'
Call POST '/ai/recommend-topics' '{"studentId":"S001"}'
Call POST '/ai/generate-quiz' '{"userId":"S001","course":"WIX1002","topic":"Loops","difficulty":"EASY","type":"MCQ","count":3}'
Call GET '/report?studentId=S001'
Call GET '/instructor/report?instructorId=I001'
Call GET '/instructor/report?instructorId=S001'
Call POST '/login' '{"userId":'
Call GET '/nope'

