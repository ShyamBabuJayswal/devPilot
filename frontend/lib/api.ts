import { serverAwake, serverMissing, serverSeen } from "@/lib/server-awake"

/** Empty online, where the website passes requests on to the server (see proxy.ts). */
export const API_URL = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080"

export type User = {
  id: string
  /** The GitHub username, or the email address of anyone else. */
  userName: string
  displayName: string
  avatarUrl: string | null
  provider: "GITHUB" | "GOOGLE" | "EMAIL"
  admin: boolean
}
export type LoginOption = { url: string; configured: boolean }
/** passwordReset is false when DevPilot cannot send emails to users yet. */
export type LoginInfo = { github: LoginOption; google: LoginOption; passwordReset: boolean }

export type SignUp = { name: string; email: string; password: string }

/** Questions, tokens and cost are for the current month. */
export type AdminUser = User & {
  /** The permanent id at GitHub or Google. People who use a password have none. */
  providerId: string | null
  active: boolean
  createdAt: string
  lastLoginAt: string | null
  repos: number
  questions: number
  geminiTokens: number
  openAiTokens: number
  openAiUsd: number
}
export type HelpMessage = {
  id: string
  userName: string
  displayName: string
  email: string
  message: string
  emailed: boolean
  resolved: boolean
  createdAt: string
}

/** The backend sends this instead of a message when the admin has deactivated the account. */
export const DEACTIVATED = "account_deactivated"
/** Sent after a Google login when the email address already has a password account. */
export const EMAIL_TAKEN = "email_taken"
export type Usage = { month: string; spentUsd: number; limitUsd: number }

export type RepoStatus = "PENDING" | "DOWNLOADING" | "INDEXING" | "READY" | "FAILED"
export type Repo = {
  id: string
  owner: string
  name: string
  description: string | null
  language: string | null
  stars: number
  commitSha: string | null
  status: RepoStatus
  errorMessage: string | null
  fileCount: number
  totalChunks: number
  indexedChunks: number
  truncated: boolean
}

export type Conversation = {
  id: string
  title: string
  updatedAt: string
  /** The secret part of the link, while the chat is shared. */
  shareToken: string | null
  /** Kept chats are not deleted by themselves. */
  kept: boolean
  /** When the chat is deleted. Every question moves this. Null for kept chats. */
  expiresAt: string | null
}
/** next is the title of the chat that a new one would replace, once there is no room left. */
export type ChatLimits = {
  keepDays: number
  chats: number
  maxChats: number
  kept: number
  maxKept: number
  next: string | null
}
export type RepoFile = { path: string; lines: number }
export type Source = {
  path: string
  startLine: number
  endLine: number
  url: string
  /** The first lines of this part. Answers saved by older versions don't have it. */
  code: string | null
}
export type Message = {
  id: string
  role: "USER" | "ASSISTANT"
  content: string
  sources: Source[]
  /** What was done to find the answer. Only known while it is being written. */
  steps?: string[]
  /** True when the answer was written earlier, for the same question. Only known right after asking. */
  saved?: boolean
}

export type SharedChat = { title: string; owner: string; name: string; sharedAt: string; messages: Message[] }

/** A file or folder in the repo. */
export type Place = { path: string; file: boolean; text: string }
/** A part of the architecture. The path is null for things outside the repo, such as a database. */
export type Part = { id: string; name: string; path: string | null; file: boolean; text: string }
export type PartLink = { from: string; to: string; text: string }
export type Overview = { summary: string; start: Place[]; folders: Place[]; parts: Part[]; links: PartLink[] }

/** The repo that people can ask about without an account. */
export type Demo = { repo: Repo; questions: string[]; perDay: number; remaining: number }

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    /** True when this chat is full but a new one will work. */
    public startNewChat = false
  ) {
    super(message)
  }
}

export function isRunning(repo: Repo) {
  return repo.status === "PENDING" || repo.status === "DOWNLOADING" || repo.status === "INDEXING"
}

async function send(path: string, init: RequestInit = {}): Promise<Response> {
  const online = API_URL === ""
  if (online && !(await serverAwake())) {
    throw new ApiError(0, "The server did not start. Please try again later.")
  }
  let response: Response
  try {
    response = await fetch(API_URL + path, {
      ...init,
      credentials: "include",
      headers: init.body ? { "Content-Type": "application/json" } : undefined,
    })
  } catch (error) {
    if (init.signal?.aborted) throw error
    if (online) serverMissing()
    throw new ApiError(0, online
      ? "Cannot reach the DevPilot server. Please try again."
      : "Cannot reach the DevPilot server. Check that the backend is running.")
  }
  if (online) {
    // These come from the host and not from the server, for example while the server starts again.
    if ([502, 503, 504].includes(response.status)) serverMissing()
    else serverSeen()
  }
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    const fieldError = body?.fieldErrors && Object.values(body.fieldErrors)[0]
    const fallback = response.status === 401 ? "Please log in again." : "Something went wrong."
    throw new ApiError(response.status, String(fieldError || body?.message || fallback))
  }
  return response
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await send(path, init)
  return response.status === 204 ? (undefined as T) : response.json()
}

const post = <T>(path: string, body?: unknown) =>
  request<T>(path, { method: "POST", body: body === undefined ? undefined : JSON.stringify(body) })
const remove = (path: string) => request<void>(path, { method: "DELETE" })

export const api = {
  loginInfo: () => request<LoginInfo>("/api/auth/login-url"),
  me: () => request<User>("/api/auth/me"),
  /** Gives a pendingId when the email address must be verified first. */
  signUp: (body: SignUp) => post<User | { pendingId: string }>("/api/auth/password/signup", body),
  verifyEmail: (body: { id: string; code: string }) => post<User>("/api/auth/password/verify", body),
  logIn: (body: { email: string; password: string }) => post<User>("/api/auth/password/login", body),
  forgotPassword: (email: string) => post<void>("/api/auth/password/forgot", { email }),
  resetPassword: (body: { token: string; password: string }) => post<void>("/api/auth/password/reset", body),
  logout: () => post<void>("/api/auth/logout"),
  sendHelp: (body: { email: string; message: string }) => post<void>("/api/help", body),
  adminUsers: () => request<AdminUser[]>("/api/admin/users"),
  setUserActive: (id: string, active: boolean) =>
    post<void>(`/api/admin/users/${id}/${active ? "activate" : "deactivate"}`),
  passwordLink: (id: string) => post<{ url: string }>(`/api/admin/users/${id}/reset-link`),
  deleteUser: (id: string) => remove(`/api/admin/users/${id}`),
  helpMessages: () => request<HelpMessage[]>("/api/admin/help"),
  setHelpResolved: (id: string, resolved: boolean) =>
    post<void>(`/api/admin/help/${id}/${resolved ? "resolve" : "reopen"}`),
  userCount: () => request<{ users: number }>("/api/user-count"),
  usage: () => request<Usage>("/api/admin/usage"),
  repos: () => request<Repo[]>("/api/repos"),
  repo: (id: string) => request<Repo>(`/api/repos/${id}`),
  files: (id: string) => request<RepoFile[]>(`/api/repos/${id}/files`),
  addRepo: (url: string) => post<Repo>("/api/repos", { url }),
  reindexRepo: (id: string) => post<Repo>(`/api/repos/${id}/reindex`),
  deleteRepo: (id: string) => remove(`/api/repos/${id}`),
  conversations: (repoId: string) => request<Conversation[]>(`/api/repos/${repoId}/conversations`),
  messages: (id: string) => request<Message[]>(`/api/conversations/${id}/messages`),
  deleteConversation: (id: string) => remove(`/api/conversations/${id}`),
  chatLimits: () => request<ChatLimits>("/api/conversations/limits"),
  setKept: (id: string, kept: boolean) =>
    kept ? post<void>(`/api/conversations/${id}/keep`) : remove(`/api/conversations/${id}/keep`),
  /** Shares the chat as it is now. The link stays the same when a chat is shared again. */
  share: (id: string) => post<{ token: string }>(`/api/conversations/${id}/share`),
  stopSharing: (id: string) => remove(`/api/conversations/${id}/share`),
  shared: (token: string) => request<SharedChat>(`/api/shared/${encodeURIComponent(token)}`),
  overview: (repoId: string) => post<Overview>(`/api/repos/${repoId}/overview`),
  demo: () => request<Demo>("/api/demo"),
  demoFiles: () => request<RepoFile[]>("/api/demo/files"),
  demoOverview: () => request<Overview>("/api/demo/overview"),
}

export type AskEvents = {
  onConversation: (conversation: Conversation) => void
  onStep: (text: string) => void
  onSources: (sources: Source[]) => void
  onText: (text: string) => void
}

/** again writes the last answer of the chat once more. */
type Question = { conversationId: string | null; question: string; deep: boolean; again: boolean }

/** Sends a question and reads the streamed answer. Returns the saved answer. */
export const ask = (repoId: string, body: Question, events: AskEvents, signal: AbortSignal) =>
  stream(`/api/repos/${repoId}/ask`, body, events, signal)

export const askDemo = (question: string, events: AskEvents, signal: AbortSignal) =>
  stream("/api/demo/ask", { question }, events, signal)

async function stream(path: string, body: unknown, events: AskEvents, signal: AbortSignal): Promise<Message> {
  const response = await send(path, { method: "POST", body: JSON.stringify(body), signal })
  const reader = response.body!.pipeThrough(new TextDecoderStream()).getReader()
  let buffer = ""
  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += value
    const blocks = buffer.split("\n\n")
    buffer = blocks.pop() ?? ""
    for (const block of blocks) {
      let event = ""
      let data = ""
      for (const line of block.split("\n")) {
        if (line.startsWith("event:")) event = line.slice(6).trim()
        else if (line.startsWith("data:")) data += line.slice(5)
      }
      if (!data) continue
      const payload = JSON.parse(data)
      if (event === "conversation") events.onConversation(payload)
      else if (event === "step") events.onStep(payload.text)
      else if (event === "sources") events.onSources(payload)
      else if (event === "text") events.onText(payload.text)
      else if (event === "done") return payload
      else if (event === "error") throw new ApiError(502, payload.message, payload.startNewChat)
    }
  }
  throw new ApiError(0, "The connection closed before the answer was finished.")
}
