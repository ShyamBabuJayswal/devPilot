# How DevPilot works

```mermaid
flowchart LR
  Browser --> Website["Website<br/>Next.js, Vercel"]
  Website -->|proxy.ts adds PROXY_KEY| API["API<br/>Spring Boot, Render"]
  API --> DB[("Postgres with pgvector<br/>Neon")]
  API --> GitHub
  API --> AI["Gemini, then OpenAI"]
```

On your own computer the browser talks to the API directly, and there is no `PROXY_KEY`.

## Reading a repo

`RepoService` checks the link and the daily limit, then `IndexingService` works in the background:

1. `GithubClient` downloads the repo as one archive. `FileFilter` leaves out files that do not help, such as binaries.
2. `CodeChunker` cuts each file into chunks of at most 100 lines that overlap a little.
3. `EmbeddingService` turns each chunk into a vector. Chunks that were read before are not sent again.
4. `ChunkStore` saves the chunks and vectors in Postgres.
5. `OverviewService` writes the overview and its diagram, once for each version of the repo.

## Answering a question

1. `AnswerCache` looks for the same question about the same version of the repo, first in memory, then in Postgres. This
   is only for the first question of a chat, because later ones depend on the messages before them.
2. `ChatService` checks the limits, and `ChunkStore` finds the 6 chunks that fit the question best.
3. `RepoAgent` asks the AI. If the code is enough, this first request is already the answer. If not, the AI replies with
   `OPEN` or `SEARCH` lines, gets that code, and tries again, up to 3 times. With **Dig deeper**, it collects code first.
4. For an issue link, the title and text of the issue become part of the question.
5. The AI gets the chunks, a short count of the files and folders (`RepoFacts`), the last messages and the question.
   `AnswerStream` sends the answer to the browser as it is written: `conversation`, `step`, `sources`, `text`, then
   `done` or `error`.

Code and issues come from strangers, so the AI is told to treat them as data and to ignore instructions in them.

## Asking the database less

- `ChatHistory` keeps open chats in memory for 10 minutes, and `RepoFacts` does the same for the list of files.
- Answers are saved with the path and lines of their code, but not the code itself, which `code_chunks` already has.
- `ChatRetention` deletes old chats when the server starts and while people use their chats, at most once an hour.

Everything in memory is only a copy. When the free server restarts, it is read from Postgres again.

## Where things are

| Folder in `backend/src/main/java/devPilot/backend` | What it does |
| --- | --- |
| `controller` | Receives requests and checks their input |
| `services` | The rules of the app: repos, chats and how long they stay, answers, demo, sharing, accounts, budget |
| `rag` | Cuts code into chunks, and stores and searches them |
| `ai` | Gemini and OpenAI, their limits, and switching between them |
| `github` | Links, downloads and issues |
| `security` | Logins, request limits, and the check that a request came through the website |

| Folder in `frontend` | What it does |
| --- | --- |
| `app` | One folder for each page |
| `components` | Chat, overview, demo, dashboard, login and the 3D scene |
| `lib/api.ts` | Every request to the API |
| `proxy.ts` | Passes requests on to the API when online |

## Who can see what

- Repos and chats belong to one account. Asking for somebody else's gives "not found".
- `/api/demo` and `/api/shared` work without a login. They show the demo repo and chats that were shared, nothing else.
- `/api/admin` checks in the database each time that the account is the admin.
- The login cookie cannot be read by scripts. The session is stored in Postgres.
