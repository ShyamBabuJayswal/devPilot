# DevPilot

Paste a public GitHub repo link, then ask questions about its code. Answers link to the files they are based on.

**Try it:** <https://dev-pilot-pearl.vercel.app> (the free server may need about a minute to wake up)

- **Demo:** anyone can ask a few questions about one repo without an account.
- **Overview:** what a repo does, where to start reading, and a diagram of how its parts connect.
- **Answers that look further:** when the first pieces of code are not enough, the AI opens files or searches again by
  itself. It also gives estimates and advice, and says that they are estimates.
- **Dig deeper:** the AI opens more files and searches again before it answers a hard question. This uses more tokens.
- **GitHub issues:** paste the link of an issue to see which files need to change.
- **30 days:** a chat is deleted 30 days after its last question. You see the date, and can keep up to 5 chats.
- **Sharing:** a link shows one chat, as it was when it was shared, to anyone who has it.

- `backend/`: API (Spring Boot 4, Java 21 or newer, Spring AI)
- `frontend/`: website (Next.js 16)
- `docker-compose.yaml`: Postgres with pgvector
- [How DevPilot works](docs/architecture.md), [Contributing](CONTRIBUTING.md), [Security](SECURITY.md)

## Quick setup for contributors

You need Docker, JDK 21 or newer, Node.js 22 and a free Gemini key. You do not need a GitHub app or email.

1. Copy `backend/.env.example` to `backend/.env`.
2. Set `TOKEN_ENCRYPTION_KEY` to at least 32 random characters, and `GEMINI_API_KEY` to your own key from
   <https://aistudio.google.com/apikey> (use a project without billing).
3. [Start the app](#start-the-app), then create an account with an email address and password. It exists only in the
   database on your computer.

The full setup below adds GitHub and Google login, emails and the admin page.

## One-time setup

1. **GitHub login.** Open <https://github.com/settings/developers>, choose **New OAuth App**, and enter:
   - Homepage URL: `http://localhost:3000`
   - Authorization callback URL: `http://localhost:8080/login/oauth2/code/github`
2. **Gemini key (free, used first).** Create one at <https://aistudio.google.com/apikey>, in a project without billing.
   Google may use what is sent on the free tier to improve its products.
3. **OpenAI key (paid, optional).** Create one at <https://platform.openai.com/api-keys>. In your project's **Limits**
   page, set a monthly spend limit and turn on **Enforce a hard limit**.
4. **Admin.** Set `ADMIN_GITHUB_ID` to the `id` shown at `https://api.github.com/users/YOUR_GITHUB_NAME`.
   That one GitHub account gets the admin page. Nobody else can become admin.
5. **Google login (optional).** At <https://console.cloud.google.com/auth/clients>, create a **Web application** client
   with the redirect URI `http://localhost:8080/login/oauth2/code/google`. For the online version, add
   `https://YOUR-WEBSITE/login/oauth2/code/google` to the same client. The Google button appears once
   `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` are set.
6. **Emails from your own Gmail (optional, free, up to 100 a day).** They carry the code that verifies a new email
   address, "Forgot password" links, and help messages to you. In `backend`, run `save-key.ps1 gmail`: it copies the code
   of `gmail-mailer.gs`, which you paste at <https://script.google.com/create>, allow with **Run**, and deploy as a
   **Web app** (execute as **Me**, access **Anyone**). Copy the web app URL and the script saves it.
   Without email, people can still sign up, but their address is not checked, and the admin page has a
   **Reset password** button that makes a link to send them.
7. **Emails through Resend instead (optional).** Verify your own domain at Resend, then set `RESEND_API_KEY`,
   `MAIL_FROM` and `HELP_EMAIL`. Without a domain, Resend only sends to the address of your Resend account.
8. **Private settings.** Open `backend/.env` (copy `backend/.env.example` if it does not exist) and fill in the values.
   `TOKEN_ENCRYPTION_KEY` needs at least 32 random characters. If you change it later, everyone has to log in again.

`backend/.env` holds secrets. Git ignores it. Do not share it.

## Start the app

Start Docker Desktop, then run these in PowerShell from this folder.

```powershell
docker compose up -d
```

Backend, in one terminal (needs JDK 21 or newer; change the path if yours is different):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.2"; cd backend; .\mvnw.cmd spring-boot:run
```

Frontend, in a second terminal:

```powershell
cd frontend; npm install; npm run dev
```

Open <http://localhost:3000>.

### API documentation

With the backend running, open Swagger UI at <http://localhost:8080/swagger-ui.html>. It lists every request and lets you
try it. Log in on the website first, because both use the same login. The requests are real, so a delete deletes.

Swagger UI is turned off online. Set `API_DOCS=false` to turn it off on your own computer too.

## Tests

The backend tests need Docker running. They use a temporary database and never call Gemini or OpenAI.

```powershell
cd backend; .\mvnw.cmd test
```

```powershell
cd frontend; npm run lint; npm run build
```

## Put it online

The website runs on Vercel, the backend on Render (from `backend/Dockerfile`) and the database on Neon. All three have a
free plan. Visitors only talk to the website, and `frontend/proxy.ts` passes requests on to the backend. The backend
refuses everything else, because only the website knows the `PROXY_KEY`.

`backend/live-settings.ps1` copies the settings for each host without showing them (`github`, `render`, `vercel`). The
online version needs a GitHub OAuth app of its own, with the callback
`https://YOUR-WEBSITE/login/oauth2/code/github`.

A free Render server sleeps after 15 minutes without a visit and usually needs about a minute to start again. The website waits
for it and says so.

### Privacy policy and terms

The pages `/privacy` and `/terms` (in `frontend/app`) describe this website. If you put your own copy online, change them
to fit it. Also change them, and their date, when DevPilot saves something new or sends data to another service. They were
not written by a lawyer.

Gemini's free plan may not serve people in the European Economic Area, Switzerland or the United Kingdom, and apps that use
Gemini must not be aimed at people under 18 ([Google's terms](https://ai.google.dev/gemini-api/terms)).

Vercel tells the website its public address, which the sitemap and link previews use. On another host, set
`VERCEL_PROJECT_PRODUCTION_URL` (without `https://`) before you build.

### The demo

The demo shows the repo in `DEMO_REPO` (`owner/name`), once the admin has added it on the dashboard. Each visitor gets 3
questions a day, and all visitors together 100 (see `app.demo` in `application.properties`). Only Gemini answers them.
The answers to the ready-made questions are saved. Visitors' own questions are never put in the database, and their
answers stay in the server's memory for up to an hour, in case somebody asks the same. To count questions, the
backend keeps a keyed hash of the visitor's address until the next day, never the address itself.

## How long chats stay

These limits are in `application.properties` as `app.chat.keep-days`, `max-chats` and `max-kept`:

- A chat is deleted 30 days after its last question, unless its user keeps it. Each user can keep 5.
- Each user can have 50 chats. After that, a new chat replaces the oldest one that is not kept. The website warns first.
- Old chats are cleaned up at most once an hour, while people use DevPilot, so this never wakes a sleeping database.

When somebody starts a chat with a question that was already asked about the same version of a repo, the saved answer is
used again for up to 7 days. The database then holds only a fingerprint of the question, not its text or who asked it.
**Answer again** writes a new answer.

## Which AI is used

Gemini is used until its free limit is reached. A second Gemini model then answers in the same chat. When that one is
used up too, the open chat asks the user to start a new chat, and new chats use
OpenAI if there is a key for it. Gemini is used again when its limit resets. A repo's embeddings come from one AI only.

All users share the free limits. So a repo is read up to 800 chunks, the most useful files first, and each user can add
one new repo a day (the admin can add more). Code that has been read before is not sent again.

To save a key without showing it, run this and then copy the key (`github`, `google`, `gmail`, `gemini`,
`openai`, `database` or `email`):

```powershell
powershell -ExecutionPolicy Bypass -File backend\save-key.ps1 gemini
```

## Monthly spending limit

The backend stops calling OpenAI when its estimated cost for the calendar month (UTC) reaches `MONTHLY_LIMIT_USD`
in `backend/.env`. The limit is shared by all users. The estimate uses the prices in
`backend/src/main/resources/application.properties`, so update them if OpenAI's prices or your models change.

## Contributing

Pull requests are welcome. Start from the `develop` branch and read [CONTRIBUTING.md](CONTRIBUTING.md) first.

## License

[MIT](LICENSE)
