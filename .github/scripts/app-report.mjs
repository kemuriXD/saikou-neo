// Labels a new app report by category and device, and flags any new issue that looks like an earlier one (#575, ADR
// 0066). It only flags: nothing is closed. Runs from .github/workflows/app-report.yml with the workflow's own token.

const CATEGORIES = ["playback", "matching", "sync", "source", "display", "other"];
const DEVICES = { tv: "device:tv", phone: "device:phone" };

// To be flagged, an issue shares at least three words with the report, and either their texts are at least 30% alike
// or the report says at least 60% of the issue's title.
const MIN_SIMILARITY = 0.3;
const MIN_TITLE_SAID = 0.6;
const MIN_SHARED_WORDS = 3;
const MAX_MATCHES = 3;
const MAX_SEARCHES = 3;

const STOP_WORDS = new Set(
  `the and for are but not you all any can had her was one our out has his how its may new now see who did get let
  put say she too use that with have this will your from they been were when what then than them into just only also
  some very after before about again there their which would could should while where here does done dont didnt cant
  wont isnt app bug report reports issue happened steps reproduce response nothing else something`.split(/\s+/),
);

/** An issue form's answers by heading. "_No response_" reads as blank. */
export function formFields(body) {
  const fields = {};
  const parts = (body ?? "").split(/^### +/m).slice(1);
  for (const part of parts) {
    const newline = part.indexOf("\n");
    const heading = (newline < 0 ? part : part.slice(0, newline)).trim();
    const value = newline < 0 ? "" : part.slice(newline + 1).trim();
    fields[heading] = value === "_No response_" ? "" : value;
  }
  return fields;
}

/** The `report:` and `device:` labels for a report's answers. Unknown answers add nothing. */
export function reportLabels(fields) {
  const labels = [];
  const category = (fields["Category"] ?? "").trim().toLowerCase();
  if (CATEGORIES.includes(category)) labels.push(`report:${category}`);
  const device = DEVICES[(fields["TV or phone"] ?? "").trim().toLowerCase()];
  if (device) labels.push(device);
  return labels;
}

/** The labels a new [issue] gets: category and device for an app report, nothing for anything else. */
export function issueLabels(issue) {
  const fromApp = (issue.labels ?? []).some((label) => (label.name ?? label) === "from-app");
  return fromApp ? reportLabels(formFields(issue.body)) : [];
}

/** The words worth comparing in [text]: lower case, three letters or more, without common words or a plural "s". */
export function words(text) {
  const found = new Set();
  for (const word of (text ?? "").toLowerCase().matchAll(/[\p{L}\p{N}]+/gu)) {
    const it = word[0];
    if (it.length < 3 || STOP_WORDS.has(it) || /^\d+$/.test(it)) continue;
    found.add(it.length > 3 && it.endsWith("s") && !it.endsWith("ss") ? it.slice(0, -1) : it);
  }
  return found;
}

/** An issue's title without a category prefix or a report code. */
function issueTitle(issue) {
  return (issue.title ?? "")
    .replace(/^(playback|matching|sync|source|display|other|tv|phone)( report)?:\s*/i, "")
    .replace(/\bSN-[A-Z0-9]+\b/gi, " ");
}

/** What an issue says: its title, plus what happened and the steps, never the form's other answers. */
function issueText(issue) {
  const fields = formFields(issue.body);
  const said =
    "What happened" in fields ? [fields["What happened"], fields["Steps to reproduce"] ?? ""].join("\n") : issue.body ?? "";
  return `${issueTitle(issue)}\n${said.replace(/\bSN-[A-Z0-9]+\b/gi, " ")}`;
}

function shared(a, b) {
  let count = 0;
  for (const word of a) if (b.has(word)) count++;
  return count;
}

/**
 * How alike [report] is to [issue], from 0 to 2, or 0 when they share too few words. Older issues have long bodies, so
 * besides how alike the whole texts are, it counts how much of the issue's title the report says.
 */
function similarity(mine, issue) {
  const theirs = words(issueText(issue));
  const both = shared(mine, theirs);
  const whole = both / (mine.size + theirs.size - both || 1);
  const title = words(issueTitle(issue));
  const inTitle = shared(mine, title);
  const titleSaid = title.size > 0 ? inTitle / title.size : 0;
  const close =
    (both >= MIN_SHARED_WORDS && whole >= MIN_SIMILARITY) || (inTitle >= MIN_SHARED_WORDS && titleSaid >= MIN_TITLE_SAID);
  return close ? whole + titleSaid : 0;
}

/** Searches for issues that might match [report]: one per longest word, in this repository's issues, open or closed. */
export function searchQueries(repository, report) {
  const longest = [...words(issueText(report))].sort((a, b) => b.length - a.length || a.localeCompare(b));
  return longest.slice(0, MAX_SEARCHES).map((word) => `repo:${repository} is:issue ${word}`);
}

/** The [candidates] most like [report], best first, at most three. Never the report itself or a pull request. */
export function duplicates(report, candidates) {
  const mine = words(issueText(report));
  const seen = new Set([report.number]);
  const scored = [];
  for (const issue of candidates) {
    if (seen.has(issue.number) || issue.pull_request) continue;
    seen.add(issue.number);
    const score = similarity(mine, issue);
    if (score > 0) scored.push({ issue, score });
  }
  scored.sort((a, b) => b.score - a.score || a.issue.number - b.issue.number);
  return scored.slice(0, MAX_MATCHES).map((it) => it.issue);
}

async function gitHub(path, init = {}) {
  const response = await fetch(`${process.env.GITHUB_API_URL ?? "https://api.github.com"}${path}`, {
    ...init,
    headers: {
      accept: "application/vnd.github+json",
      authorization: `Bearer ${process.env.GITHUB_TOKEN}`,
      "x-github-api-version": "2022-11-28",
      ...(init.body ? { "content-type": "application/json" } : {}),
    },
  });
  if (!response.ok) throw new Error(`${init.method ?? "GET"} ${path}: ${response.status} ${await response.text()}`);
  return response.json();
}

async function main() {
  const { readFile } = await import("node:fs/promises");
  const event = JSON.parse(await readFile(process.env.GITHUB_EVENT_PATH, "utf8"));
  const report = event.issue;
  const repository = process.env.GITHUB_REPOSITORY;
  const path = `/repos/${repository}/issues/${report.number}`;
  const addLabels = (labels) => gitHub(`${path}/labels`, { method: "POST", body: JSON.stringify({ labels }) });

  // Labels first, so a search that fails can't leave the report unlabelled.
  const labels = issueLabels(report);
  if (labels.length > 0) await addLabels(labels);
  console.log(`#${report.number}: labels ${labels.join(", ") || "none"}`);

  const candidates = [];
  for (const query of searchQueries(repository, report)) {
    const found = await gitHub(`/search/issues?per_page=50&q=${encodeURIComponent(query)}`);
    candidates.push(...found.items);
  }
  const matches = duplicates(report, candidates);
  if (matches.length > 0) {
    await addLabels(["possible-duplicate"]);
    const links = matches.map((issue) => `- #${issue.number}`).join("\n");
    const body = `This might be the same problem as:\n\n${links}\n\nIt's only flagged, so nothing was closed.`;
    await gitHub(`${path}/comments`, { method: "POST", body: JSON.stringify({ body }) });
  }
  console.log(`#${report.number}: matches ${matches.map((it) => `#${it.number}`).join(", ") || "none"}`);
}

// Tests import the functions above; only the workflow runs this file directly.
if (process.argv[1]?.endsWith("app-report.mjs")) {
  await main();
}
