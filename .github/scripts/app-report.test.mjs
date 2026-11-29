import assert from "node:assert/strict";
import { test } from "node:test";
import { duplicates, formFields, issueLabels, reportLabels, searchQueries, words } from "./app-report.mjs";

const appReport = (what, category = "Playback", device = "Phone") => ({
  number: 90,
  title: `${category}: ${what.split(/\s+/).slice(0, 8).join(" ")}`,
  body: [
    "### What happened", "", what, "",
    "### Steps to reproduce", "", "_No response_", "",
    "### Category", "", category, "",
    "### TV or phone", "", device, "",
    "### Build and device", "", "0.1.0-alpha, Nothing A001, Android 16 (36)", "",
    "### Report code", "", "SN-4K7QX", "",
    "### Anything else", "", "_No response_",
  ].join("\n"),
});

test("form fields are read by heading and an empty answer is blank", () => {
  const fields = formFields(appReport("Froze after the opening").body);

  assert.equal(fields["What happened"], "Froze after the opening");
  assert.equal(fields["Steps to reproduce"], "");
  assert.equal(fields["Category"], "Playback");
  assert.equal(fields["Report code"], "SN-4K7QX");
});

test("a report gets its category and device labels", () => {
  assert.deepEqual(reportLabels(formFields(appReport("x", "Playback", "Phone").body)), ["report:playback", "device:phone"]);
  assert.deepEqual(reportLabels(formFields(appReport("x", "sync", "TV").body)), ["report:sync", "device:tv"]);
});

test("a missing or unknown category or device adds no label", () => {
  assert.deepEqual(reportLabels(formFields(appReport("x", "", "TV").body)), ["device:tv"]);
  assert.deepEqual(reportLabels(formFields(appReport("x", "Weather", "Fridge").body)), []);
  assert.deepEqual(reportLabels({}), []);
});

test("words skip short and common words and fold case", () => {
  assert.deepEqual([...words("The PLAYER froze after the opening, it froze!")].sort(), ["froze", "opening", "player"]);
  assert.deepEqual([...words("再生が止まる")], ["再生が止まる"]);
});

test("searches look for the report's longest words", () => {
  const queries = searchQueries("kemuriXD/saikou-neo", appReport("Subtitles disappear after skipping the intro on episode two"));

  assert.ok(queries.length >= 1 && queries.length <= 3, queries.join("\n"));
  for (const query of queries) assert.match(query, /^repo:kemuriXD\/saikou-neo is:issue /);
  assert.ok(queries.some((query) => query.includes("subtitle")), queries.join("\n"));
  assert.ok(!queries.some((query) => /playback|sn-4k7qx|nothing|android/i.test(query)), queries.join("\n"));
});

test("a report with no usable words searches nothing", () => {
  assert.deepEqual(searchQueries("o/r", appReport("it is")), []);
});

test("close matches are flagged, best first, three at most", () => {
  const report = appReport("Subtitles disappear after skipping the intro on episode two");
  const found = duplicates(report, [
    { number: 12, title: "Subtitles disappear after skipping intro", body: "Skip intro, then the subtitles are gone." },
    { number: 13, title: "Subtitles vanish when I skip the intro", body: "" },
    { number: 14, title: "Login button does nothing", body: "Pressing sign in on the phone does nothing." },
    { number: 15, title: "Subtitles disappear after skip intro", body: "Episode two, subtitles disappear after skipping the intro." },
    { number: 16, title: "Subtitles disappear after skipping the intro on episode two", body: "" },
  ]);

  assert.deepEqual(found.map((issue) => issue.number), [16, 15, 12]);
});

test("the report itself and pull requests are never matches", () => {
  const report = appReport("Subtitles disappear after skipping the intro");
  const found = duplicates(report, [
    { ...report },
    { number: 40, title: report.title, body: report.body, pull_request: {} },
  ]);

  assert.deepEqual(found, []);
});

test("sharing only a word or two is not a match", () => {
  const report = appReport("Playback froze");
  const found = duplicates(report, [
    { number: 21, title: "Playback froze on the details page after a long time", body: "The details page froze." },
    { number: 22, title: "Froze", body: "" },
  ]);

  assert.deepEqual(found, []);
});

test("other issues match on what they say, not on form headings or blank answers", () => {
  const report = appReport("Home rows never load");
  const formOnly = {
    number: 30,
    title: "Bug report SN-1AAAA",
    body: "### What happened\n\nSomething else\n\n### Steps to reproduce\n\n_No response_\n\n### Build and device\n\nNothing A001",
  };

  assert.deepEqual(duplicates(report, [formOnly]), []);
});

test("an older issue with a long body matches when the report says most of its title", () => {
  const report = appReport("On the Schedule screen the rows get cut off under the day tabs when I scroll down");
  const long = `When you scroll down the list, the rows slide up. ${"Unrelated detail about layout and padding. ".repeat(40)}`;
  const found = duplicates(report, [
    { number: 529, title: "Schedule rows get cut off under the day tabs", body: long },
    { number: 530, title: "Schedule shows the wrong day after midnight", body: long },
  ]);

  assert.deepEqual(found.map((issue) => issue.number), [529]);
});

test("plurals count as the same word", () => {
  assert.deepEqual([...words("cards rows progress bus")], ["card", "row", "progress", "bus"]);
});

test("only app reports get category and device labels", () => {
  const report = appReport("Froze", "Playback", "TV");

  assert.deepEqual(issueLabels({ ...report, labels: [{ name: "from-app" }] }), ["report:playback", "device:tv"]);
  assert.deepEqual(issueLabels({ ...report, labels: [{ name: "bug" }] }), []);
});

test("any issue is checked for duplicates, form or not", () => {
  const feature = {
    number: 91,
    title: "Download episodes to watch offline",
    body: "### What someone can do when this is finished\n\nDownload episodes to watch offline on the phone.\n\n### Done when\n\n- It works",
  };
  const found = duplicates(feature, [
    { number: 50, title: "Watch downloaded episodes offline", body: "Let people download episodes and watch them offline." },
  ]);

  assert.deepEqual(found.map((issue) => issue.number), [50]);
});
