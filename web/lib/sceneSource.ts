import type { MediaType } from "./types";

type Release = { type: MediaType; title: string; year?: number };
type Candidate = {
  id: number; adult?: boolean; title?: string; name?: string; original_title?: string;
  original_name?: string; release_date?: string; first_air_date?: string;
};

export function parseRelease(raw: string, categories: string[]): Release | null {
  const title = raw.replace(/[._\s]+/g, " ").trim();
  if (!title || title.length > 300) return null;
  if (categories.includes("Movies")) {
    const movie = title.match(/^(.+)\s+((?:19|20)\d{2})(?=\s|$)/);
    return movie ? { type: "movie", title: movie[1], year: Number(movie[2]) } : null;
  }
  if (categories.includes("TV")) {
    const episode = title.search(/\s+(?:S\d{1,3}(?:E\d{1,4})?|\d{1,3}x\d{1,4}|Season\s+\d+|(?:19|20)\d{2}\s+\d{2}\s+\d{2})\b/i);
    if (episode < 1) return null;
    const show = title.slice(0, episode);
    const premiere = show.match(/\s+((?:19|20)\d{2})$/);
    return { type: "tv", title: show.slice(0, premiere?.index), year: premiere ? Number(premiere[1]) : undefined };
  }
  return null;
}

function parseFeed(xml: string) {
  if (xml.length > 512 * 1024) throw new Error("Oversized SceneSource response");
  const doc = new DOMParser().parseFromString(xml, "application/xml");
  const entries = new Map<string, Release>();
  doc.querySelectorAll("rss > channel > item").forEach(item => {
    const entry = parseRelease(item.querySelector("title")?.textContent ?? "",
      Array.from(item.querySelectorAll("category"), category => category.textContent?.trim() ?? ""));
    if (entry) entries.set(JSON.stringify(entry).toLowerCase(), entry);
  });
  if (!entries.size) throw new Error("No SceneSource releases");
  return Array.from(entries.values());
}

function normalize(title: string) {
  return title.normalize("NFD").toLowerCase().replace(/[\u0300-\u036f]/g, "").replace(/&/g, " and ")
    .replace(/[^a-z0-9]+/g, " ").replace(/\b(the|a|an)\b/g, " ").trim().replace(/\s+/g, " ");
}

export function matchRelease(entry: Release, results: Candidate[]) {
  const query = normalize(entry.title);
  if (!query) return;
  let best: number | undefined;
  let distance = 2;
  for (const item of results) {
    if (item.adult || !(item.id > 0)) continue;
    const date = (item.release_date || item.first_air_date)?.slice(0, 4);
    const difference = entry.year ? Math.abs(Number(date) - entry.year) : 0;
    if (difference < distance && [item.title, item.name, item.original_title, item.original_name]
      .some(name => name && normalize(name) === query)) {
      best = item.id;
      distance = difference;
    }
  }
  return best;
}

export function createSceneSourceLoader(readXml: () => Promise<string>, search: (entry: Release) => Promise<Candidate[]>) {
  let expires = 0;
  let snapshot: Release[] = [];
  let pending: Promise<void> | undefined;
  const rows = new Map<MediaType, Promise<number[]>>();

  async function resolve(type: MediaType) {
    const entries = snapshot.filter(entry => entry.type === type).slice(0, 20);
    const ids = new Set<number>();
    // Two searches per row at once. Keep the feed order even when the results race.
    for (let i = 0; i < entries.length; i += 2) {
      const matches = await Promise.all(entries.slice(i, i + 2).map(async entry =>
        search(entry).then(results => matchRelease(entry, results)).catch(() => undefined)));
      for (const id of matches) if (id) ids.add(id);
    }
    return Array.from(ids);
  }

  return async (type: MediaType) => {
    if (Date.now() >= expires) {
      pending ??= readXml().then(parseFeed).then(entries => {
        snapshot = entries;
        rows.clear();
        expires = Date.now() + 30 * 60_000;
      }).catch(() => { expires = Date.now() + 60_000; }).finally(() => { pending = undefined; });
      await pending;
    }
    if (!rows.has(type)) rows.set(type, resolve(type));
    return (await rows.get(type)!).map(id => ({ type, id }));
  };
}
