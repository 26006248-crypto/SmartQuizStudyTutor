# Member 4 demo

Build and run from this directory with JDK 17 or later in PowerShell.

```powershell
New-Item -ItemType Directory -Force out | Out-Null
javac -encoding UTF-8 -d out (Get-ChildItem -Filter *.java).FullName
java -cp out member4.TutorApp
```

Use student ID `S001` or instructor ID `I001` with the corresponding role. Demo data stays in memory until the application closes. The instructor can export a text report in this directory.

For live explanations, copy `config.example.txt` to `config.txt` in the working directory and fill in `API_KEY`, `API_URL` and `API_MODEL`. The URL must be an HTTPS Chat Completions endpoint. Only use quiz content you are allowed to send to the configured provider. Successful prompts and replies are appended to the local `ai_log.txt`.

To exercise offline handling, sign in as `S001`, answer the first question with option A and click **Explain this mistake** without a local configuration file. When the notice appears, click **Next question** to continue.
