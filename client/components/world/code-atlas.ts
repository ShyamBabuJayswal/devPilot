import type { Excerpt } from "@/components/world/store"

/** The code printed on the sheets. It is DevPilot's own, shortened. */
const SNIPPETS = [
  `export async function ask(repoId, body) {
  const response = await send(
    "/api/repos/" + repoId + "/ask",
    { method: "POST", body }
  )
  const reader = response.body
    .pipeThrough(new TextDecoderStream())
    .getReader()
  let buffer = ""
  while (true) {
    const { done, value } =
      await reader.read()
    if (done) break
    buffer += value
    const blocks = buffer.split("\\n\\n")
    buffer = blocks.pop() ?? ""
    for (const block of blocks) {
      handle(parse(block))
    }
  }
}`,
  `@Service
public class ChatService {
  private final ChunkStore chunks;
  private final BudgetService budget;

  public Answer ask(Repo repo, String q) {
    // Stop before spending too much
    budget.reserve(estimate(q));
    float[] vector = embed(q);
    List<CodeChunk> found =
        chunks.nearest(repo, vector);
    if (found.isEmpty()) {
      return Answer.notFound();
    }
    return model.stream(prompt(found, q));
  }

  private String prompt(List found) {
    return String.join("\\n", found);
  }
}`,
  `create table code_chunk (
  id bigserial primary key,
  repo_id uuid not null,
  path text not null,
  start_line int not null,
  end_line int not null,
  content text not null,
  embedding vector(1536)
);

select path, start_line, end_line
from code_chunk
where repo_id = :repo
order by embedding <=> :question
limit 8;

create index on code_chunk (repo_id);`,
  `public List<CodeChunk> split(String text) {
  String[] lines = text.split("\\n");
  List<CodeChunk> chunks = new ArrayList<>();
  int start = 0;
  while (start < lines.length) {
    int end = findEnd(lines, start);
    chunks.add(chunk(lines, start, end));
    // Overlap keeps the context together
    start = Math.max(end - 5, start + 1);
  }
  return chunks;
}

private int findEnd(String[] l, int from) {
  int size = 0;
  for (int i = from; i < l.length; i++) {
    size += l[i].length();
    if (size > LIMIT) return i;
  }
  return l.length;
}`,
  `export function Dashboard() {
  const [url, setUrl] = useState("")
  const repos = useQuery({
    queryKey: ["repos"],
    queryFn: api.repos,
  })
  const add = useMutation({
    mutationFn: api.addRepo,
    onSuccess: () => setUrl(""),
  })

  return (
    <main>
      <h1>Your repos</h1>
      <AddRepo url={url} onAdd={add} />
      {repos.data?.map((repo) => (
        <RepoRow key={repo.id} repo={repo} />
      ))}
    </main>
  )
}`,
]

const KEYWORDS =
  /^(import|def|func|fn|public|static|export|async|function|const|let|while|if|for|of|return|await|new|private|final|class|int|void|create|table|select|from|where|order|by|limit|index|on|not|null|primary|key|float|true|break)$/

export const TILES = 4
/** The last tiles are kept for excerpts of real files. */
export const EXCERPTS = 3
export const PLAIN = TILES * TILES - EXCERPTS

export const EXCERPT_ROWS = 18
const EXCERPT_TOP = 0.05
/** Short excerpts are spaced out, so that they fill their sheet. */
const rowHeight = (rows: number) => Math.min(0.9 / rows, 0.085)
/** Where a range of rows sits on a sheet, measured from its top. */
export const rowsAt = (first: number, end: number, rows: number) =>
  [EXCERPT_TOP + first * rowHeight(rows), EXCERPT_TOP + end * rowHeight(rows)] as const

export type Atlas = ReturnType<typeof createAtlas>

/** Draws a sheet of tiles. Red holds plain code, green keywords and blue strings, so themes can recolour it. */
export function createAtlas(tileWidth: number, tileHeight: number) {
  const canvas = document.createElement("canvas")
  canvas.width = tileWidth * TILES
  canvas.height = tileHeight * TILES
  const context = canvas.getContext("2d")!
  const mono = getComputedStyle(document.documentElement).getPropertyValue("--font-geist-mono")

  function tile(index: number, size: number, draw: () => void) {
    const x = (index % TILES) * tileWidth
    const y = Math.floor(index / TILES) * tileHeight
    context.save()
    context.beginPath()
    context.rect(x, y, tileWidth, tileHeight)
    context.clip()
    context.fillStyle = "#000"
    context.fillRect(x, y, tileWidth, tileHeight)
    context.beginPath()
    context.rect(x, y, tileWidth * 0.95, tileHeight)
    context.clip()
    context.translate(x, y)
    context.font = `500 ${size}px ${mono || "monospace"}, monospace`
    context.textBaseline = "middle"
    draw()
    context.restore()
  }

  function print(line: string, x: number, y: number) {
    for (const part of line.match(/\/\/.*|"[^"]*"|'[^']*'|\w+|\s+|[^\w\s"']+|["']/g) ?? []) {
      const kind = /^["']./.test(part) ? "#00f" : KEYWORDS.test(part) ? "#0f0" : "#f00"
      context.fillStyle = part.startsWith("//") ? "#800" : kind
      context.fillText(part, x, y)
      x += context.measureText(part).width
    }
  }

  for (let index = 0; index < PLAIN; index++) {
    const lines = SNIPPETS[index % SNIPPETS.length].split("\n")
    const skip = Math.floor(index / SNIPPETS.length) * 4
    tile(index, tileHeight / 27, () => {
      for (let row = 0; row < 17; row++)
        print(lines[(row + skip) % lines.length], tileWidth * 0.08, tileHeight * (0.075 + row * 0.0535))
    })
  }

  return {
    canvas,
    /** Prints an excerpt with its own line numbers. Returns how many rows it takes. */
    drawExcerpt(slot: number, { code, startLine }: Excerpt) {
      const lines = code.replace(/\t/g, "  ").split("\n").slice(0, EXCERPT_ROWS)
      const indents = lines.filter((line) => line.trim()).map((line) => line.search(/\S/))
      const indent = Math.min(...indents, 40)
      const digits = String(startLine + lines.length - 1).length
      const height = rowHeight(lines.length)
      tile(PLAIN + slot, tileHeight / (lines.length > 12 ? 32 : 29), () => {
        const letter = context.measureText("0").width
        lines.forEach((line, row) => {
          const y = tileHeight * (EXCERPT_TOP + (row + 0.5) * height)
          context.fillStyle = "#700"
          context.fillText(String(startLine + row).padStart(digits), tileWidth * 0.06, y)
          print(line.slice(indent), tileWidth * 0.06 + letter * (digits + 1.5), y)
        })
      })
      return lines.length
    },
  }
}
