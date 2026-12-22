<div align="center">

# DevPilot — AI Codebase Assistant

**Connect your GitHub, index any repository, and chat with your code.**
Answers are grounded in your actual files and come with clickable citations — and everything runs on **local, free AI models** (Ollama). No paid API keys.

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring_AI-2.0-6DB33F?logo=spring&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![Vite](https://img.shields.io/badge/Vite-646CFF?logo=vite&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16_+_pgvector-4169E1?logo=postgresql&logoColor=white)
![Ollama](https://img.shields.io/badge/Ollama-local_LLM-000000?logo=ollama&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-compose-2496ED?logo=docker&logoColor=white)

</div>

---

## Table of Contents

- [What is DevPilot?](#what-is-devpilot)
- [Screenshots](#screenshots)
- [Features](#features)
- [How it works (in simple words)](#how-it-works-in-simple-words)
- [Tech stack](#tech-stack)
- [Project structure](#project-structure)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [API overview](#api-overview)
- [Performance tips](#performance-tips)
- [Troubleshooting](#troubleshooting)
- [Roadmap](#roadmap)

---

## What is DevPilot?

Ever opened a big repository and wondered *"where is login handled?"* or *"how does this flow work?"*

**DevPilot** lets you ask those questions in plain English. You sign in with GitHub, pick a repository, and DevPilot reads it for you. Then you chat with it, and every answer points back to the exact files it used.

> Think of it as **ChatGPT that has read your code** — but running on your own machine.

---

## Screenshots

<div align="center">

### Landing page
<img src="docs/screenshots/landing.png" alt="DevPilot landing page" width="850" />

### Sign in with GitHub
<img src="docs/screenshots/login.png" alt="DevPilot login page" width="850" />

### Your repositories (sync, index, chat)
<img src="docs/screenshots/repositories.png" alt="DevPilot repositories dashboard" width="850" />

### Chat with your code (streamed answers + source citations)
<img src="docs/screenshots/chat.png" alt="DevPilot chat with citations" width="850" />

### Settings
<img src="docs/screenshots/settings.png" alt="DevPilot settings page" width="850" />

</div>

---

## Features

| Feature | Description |
|---|---|
| **GitHub login** | Secure OAuth2 sign-in. Your GitHub token is stored **encrypted**. |
| **Repository sync** | Lists all your repos (public and private) straight from GitHub. |
| **One-click indexing** | Reads the repo, skips junk (`node_modules`, lock files, binaries), and splits code into searchable pieces. |
| **Live progress** | Watch indexing progress in real time (files processed, chunks created). |
| **Chat with your code** | Ask questions and get answers that stream in word by word. |
| **Line-level citations** | Every answer shows the source file and line range (for example `services/UserService.java:12-48`) as chips that open on GitHub at those lines. |
| **Re-index** | Rebuild the index of a ready repository with one click to pick up new code. |
| **Safe re-index** | The old index stays in use until the new one is complete. If a re-index fails, the previous index keeps working and the card shows "Last re-index failed". You can keep chatting while a re-index runs. |
| **Retrieval evaluation** | Store test questions per repository with the files they should find, run them through retrieval and compare runs (hit@k, MRR, average chunks, keyword recall). A button adds 8 default questions. |
| **Restart recovery** | If the backend stops during indexing, the repository is marked as interrupted on the next start so it can be retried. |
| **Chat sessions** | Multiple conversations per repo, saved in the database. |
| **Code blocks** | Rendered Markdown with copy and download buttons. |
| **Light / dark theme** | Switch from the header. |
| **100% local AI** | Uses [Ollama](https://ollama.com) — free, private, no API key. |

---

## How it works (in simple words)

DevPilot uses a technique called **RAG — Retrieval-Augmented Generation**. In plain English: *"before the AI answers, we first look up the relevant pieces of your code and show them to it."*

### Step 1 — Indexing (done once per repo)

```mermaid
flowchart LR
    A["Click Index"] --> B["POST /api/repos/id/index"]
    B --> C["Validate and set status INDEXING"]
    C --> D["Background job"]
    D --> E["Fetch file tree from GitHub"]
    E --> F["Filter out junk files"]
    F --> G["Split files into chunks"]
    G --> H["Turn chunks into vectors - Ollama embeddings"]
    H --> I[("Store in PostgreSQL + pgvector")]
    I --> J["Status READY"]
```

1. You click **Index**. The server replies immediately and keeps working in the background.
2. It downloads the repo's files from GitHub, skipping `node_modules`, lock files, huge or binary files.
3. Each file is cut into small **chunks** along line boundaries. Every chunk remembers its line range and starts with a header such as `// File: src/App.java (lines 10-40)`, so answers can cite exact lines.
4. Each chunk is converted into a list of numbers (an **embedding**) that captures its *meaning*.
5. Those numbers are stored in **pgvector**, a vector search extension for PostgreSQL.
6. The dashboard polls the status and unlocks chat when it's **READY**.

**Safe re-indexing.** Every indexing run gets its own id, and every chunk stores the id of the run that created it. Search only uses the chunks of the repository's active run. A new run becomes active only after it finished successfully, and only then are the old chunks deleted. If a run fails, its own chunks are removed and the previous index is left untouched. Indexing runs on a small background pool of two threads, and a double click on Index cannot start two runs.

### Step 2 — Chatting

```mermaid
sequenceDiagram
    actor U as User
    participant FE as React app
    participant BE as Spring Boot
    participant DB as pgvector
    participant AI as Ollama

    U->>FE: "How does GitHub login work?"
    FE->>BE: POST /api/chat/sessions/id/messages
    BE->>BE: Check session and that repo is READY
    BE->>BE: Save the question
    BE->>DB: Find the 8 most similar code chunks
    DB-->>BE: Chunks plus file paths
    BE->>AI: System rules + code context + question
    AI-->>BE: Answer, token by token
    BE-->>FE: Server-Sent Events stream
    FE-->>U: Answer types out live with citations
    BE->>BE: Save the full answer and citations
```

The server streams the answer using **SSE (Server-Sent Events)**, a one-way live connection. The events are:

| Event | What it carries |
|---|---|
| `user_message` | Your saved question |
| `token` | One piece of the answer (sent many times) |
| `assistant_message` | The full answer plus citations |
| `done` | The stream is finished |

### Measuring retrieval quality

The answer can only be as good as the code chunks that retrieval finds. The **Evaluate** link on a repository card opens a page to measure this without calling the chat model:

1. Add test questions, each with the file paths a good answer should be based on (for example `src/auth/LoginService.java`, or a folder such as `src/auth/`). **Add default questions** creates up to 8 common questions (purpose, entry point, build tool, authentication, configuration, tests, data model, API routes) with files picked from the index.
2. Click **Run evaluation** with a label such as `baseline`. Every question goes through the same retrieval that chat uses.
3. Compare runs in the table:
   - **Hit@k**: share of questions where an expected file is among the top k chunks.
   - **MRR** (mean reciprocal rank): 1.000 when the first chunk is always from an expected file, 0.500 when it is usually the second.
   - **Avg chunks**: how many chunks were returned per question.
   - **Keyword recall**: share of the optional keywords found in the retrieved text.

---

## Tech stack

**Backend** (`backend/java-project`)
- Java 21, Spring Boot 4.1, Maven
- Spring Security with GitHub OAuth2 (session cookie)
- Spring Data JPA, PostgreSQL 16
- **Spring AI 2.0** — chat client, embeddings, pgvector vector store
- Ollama: `qwen2.5:7b` (chat) and `mxbai-embed-large` (embeddings, 1024 dimensions)
- Lombok, Jakarta Validation

**Frontend** (`frontend`)
- React 19 + Vite (plain JavaScript / JSX)
- React Router, TanStack Query
- `react-markdown` + `remark-gfm`, `lucide-react`, `sonner` (toasts), `next-themes`

**Infrastructure**
- Docker Compose for PostgreSQL with pgvector

---

## Project structure

```text
Java_Project/
├── docker-compose.yml            # PostgreSQL + pgvector
├── docs/screenshots/             # Images used in this README
├── backend/java-project/
│   ├── pom.xml
│   └── src/main/java/com/parasparte12/javaproject/
│       ├── config/               # Security, CORS, crypto, async executor
│       ├── controllers/          # Auth, Repo, Chat REST endpoints
│       ├── dto/                  # Request / response records
│       ├── entity/               # User, Repository, ChatSession, ChatMessage, EvalQuestion, EvalRun
│       ├── exceptions/           # Global error handling
│       ├── repository/           # Spring Data JPA repositories
│       ├── security/             # OAuth2 user service, current user
│       └── services/
│           ├── github/           # GitHub API client and rate limiter
│           ├── indexing/         # File filter, chunker, indexing service
│           ├── ai/               # Retriever, prompt builder, SSE streaming
│           ├── evaluation/       # Retrieval metrics, default questions, evaluation service
│           ├── ChatService.java
│           ├── RepoService.java
│           └── UserService.java
└── frontend/src/
    ├── components/               # AppShell, dashboard, chat and evaluation UI
    ├── hooks/                    # useAuth, useRepos, useChat, useEvaluation
    ├── lib/                      # API client, SSE stream reader, helpers
    ├── pages/                    # Landing, Login, Dashboard, Chat
    └── provider/                 # Query, Theme, RequireAuth
```

---

## Getting started

### Prerequisites

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 21 | `java -version` |
| Node.js | 20+ | `node -v` |
| Docker Desktop | any recent | `docker -v` |
| [Ollama](https://ollama.com/download) | latest | `ollama -v` |
| A GitHub account | — | — |

### 1. Clone the project

```bash
git clone https://github.com/parasparte12/Java_Project.git
cd Java_Project
```

### 2. Create a GitHub OAuth app

1. Go to **GitHub → Settings → Developer settings → OAuth Apps → New OAuth App**.
2. Fill in:
   - **Homepage URL:** `http://localhost:5173`
   - **Authorization callback URL:** `http://localhost:8080/login/oauth2/code/github`
3. Copy the **Client ID** and generate a **Client Secret**.

> **Warning:** Never commit your client secret. Keep it in a `.env` file or environment variables.

### 3. Add your secrets

Create a `.env` file in the project root (it is git-ignored):

```env
POSTGRES_PASSWORD=choose-a-strong-password
```

Then provide the GitHub client ID and secret as environment variables. The exact names are in
`backend/java-project/src/main/resources/application.properties` (see [Configuration](#configuration)).

### 4. Start the database

```bash
docker compose up -d postgres
```

This starts PostgreSQL 16 with pgvector on **port 5433**.

> **Warning:** Never run `docker compose down -v` — it deletes your database volume (indexed repos and chats).

### 5. Download the AI models

```bash
ollama pull qwen2.5:7b
ollama pull mxbai-embed-large
```

Make sure Ollama is running (`ollama list` should work).

### 6. Run the backend

```bash
cd backend/java-project
./mvnw spring-boot:run        # Windows PowerShell: .\mvnw.cmd spring-boot:run
```

The API starts on **http://localhost:8080**. On first start, Hibernate creates the tables and Spring AI creates the `vector_store` table (1024 dimensions).

### 7. Run the frontend

```bash
cd frontend
npm install
npm run dev
```

Open **http://localhost:5173**, sign in with GitHub, click **Index** on a repository, and start chatting.

### 8. Run the tests

```bash
cd backend/java-project
./mvnw test
```

The unit tests need no database and no Ollama. The full application test (`contextLoads`) starts the whole app, so it only runs when Postgres and Ollama are up, the variables from `.env` are set, and `DEVPILOT_IT=true` is set as well.

---

## Configuration

Main settings live in `backend/java-project/src/main/resources/application.properties`.

| Setting | Purpose | Default |
|---|---|---|
| `spring.datasource.*` | PostgreSQL connection (`localhost:5433`) | — |
| `spring.ai.ollama.base-url` | Where Ollama runs | `http://localhost:11434` |
| `spring.ai.ollama.chat.model` | Chat model | `qwen2.5:7b` |
| `spring.ai.ollama.embedding.model` | Embedding model | `mxbai-embed-large` |
| `spring.ai.vectorstore.pgvector.dimensions` | Vector size — **must match the embedding model** | `1024` |
| `app.frontend-url` | Where to redirect after login | `http://localhost:5173` |
| `app.indexing.max-file-bytes` | Skip files larger than this | `102400` |
| `app.indexing.chunk-size` | Maximum characters per chunk | `800` |
| `app.indexing.chunk-overlap` | Characters repeated between neighbouring chunks (capped at half the chunk size) | `100` |
| `app.github.api-delay-ms` | Small pause between GitHub requests | `50` |

> **Note:** If you change the embedding model, the vector dimension changes too, and you must **re-index** your repositories.

---

## API overview

All endpoints need a logged-in session (cookie), except login.

**Auth**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/auth/login-url` | GitHub login URL |
| GET | `/api/auth/me` | Current user |
| POST | `/api/auth/logout` | Log out |

**Repositories**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/repos?refresh=true` | List repos (sync from GitHub) |
| GET | `/api/repos/{id}` | One repo |
| POST | `/api/repos/{id}/index` | Start indexing (returns immediately) |
| GET | `/api/repos/{id}/status` | Indexing progress |

**Chat**
| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/chat/sessions` | Create a chat for a repo |
| GET | `/api/chat/sessions?repositoryId=` | List chats of a repo |
| GET | `/api/chat/sessions/{id}` | Message history |
| POST | `/api/chat/sessions/{id}/messages` | Ask a question (SSE stream) |

**Evaluation**
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/repos/{id}/eval/questions` | List test questions |
| POST | `/api/repos/{id}/eval/questions` | Add a question (`question`, `expectedPaths`, `keywords`) |
| DELETE | `/api/repos/{id}/eval/questions/{questionId}` | Delete a question |
| POST | `/api/repos/{id}/eval/questions/seed` | Add the 8 default questions |
| GET | `/api/repos/{id}/eval/runs` | Last 10 runs with per-question results |
| POST | `/api/repos/{id}/eval/runs` | Run all questions through retrieval (`label` is optional) |

---

## Performance tips

Local models run on your own hardware, so speed depends on your machine.

- **Slow first answer?** The model is loading into memory. Keep it loaded: `setx OLLAMA_KEEP_ALIVE "60m"` (Windows), then restart Ollama.
- **No GPU?** Use a smaller chat model, for example `qwen2.5-coder:3b`, and change `spring.ai.ollama.chat.model`.
- **Want faster prompts?** Lower `TOP_K_CHUNKS` in `RagSettings.java` (fewer chunks sent to the model).
- Check whether Ollama uses your GPU with `ollama ps`.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `password authentication failed` (28P01) | The backend isn't receiving `POSTGRES_PASSWORD`. Set it in your environment or `.vscode/launch.json` `envFile`. |
| `Connection to localhost:5433 refused` | Start the DB: `docker compose up -d postgres`. |
| `expected 1536 dimensions, not 1024` | The vector table was created with the wrong size. Make sure `pgvector.dimensions=1024`. |
| Red toast `... is not valid JSON` while chatting | Make sure the backend sends each token as JSON (`ChatStreamHandler.appendToken`). |
| Chat stays on "thinking" for a long time | See [Performance tips](#performance-tips). |
| Card says "Indexing was interrupted by a restart" | The backend stopped while indexing. Click **Retry** or **Re-index** to run it again. |
| Blank frontend page | Open the browser console; check imports and that files containing JSX end in `.jsx`. |

---

## Roadmap

- [x] Line numbers in citations (jump to the exact lines)
- [ ] Save partial answers when you press **Stop**
- [ ] Re-index only changed files (incremental indexing)
- [ ] Rename and delete chat sessions
- [ ] Syntax highlighting in code blocks
- [ ] Deployment guide (Docker for the whole stack)
- [ ] Automated tests

---

<div align="center">

Built with curiosity by **[Paras Parte](https://github.com/parasparte12)**

</div>
