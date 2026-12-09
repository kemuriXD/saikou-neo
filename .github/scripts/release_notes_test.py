"""Tests for release_notes.py. Run with: python3 .github/scripts/release_notes_test.py"""

import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
import urllib.error
from contextlib import redirect_stdout

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import release_notes as rn  # noqa: E402

REPO = "owner/app"


def commit(sha, subject):
    return (sha * 40)[:40], subject


class NotesTest(unittest.TestCase):
    def test_groups_tv_and_phone_apart(self):
        notes = rn.build_notes(
            [
                commit("a", "feat(tv): show each server's qualities (#328)"),
                commit("b", "feat(phone): scan or type the pairing code (#248)"),
            ],
            REPO,
        )
        self.assertEqual(
            notes,
            "### TV\n"
            f"* [aaaaaaa](https://github.com/{REPO}/commit/{'a' * 40}): Show each server's qualities ([#328](https://github.com/{REPO}/pull/328))\n"
            "\n### Phone\n"
            f"* [bbbbbbb](https://github.com/{REPO}/commit/{'b' * 40}): Scan or type the pairing code ([#248](https://github.com/{REPO}/pull/248))",
        )

    def test_one_platform_shows_only_its_section(self):
        notes = rn.build_notes([commit("a", "fix(shared): keep the token")], REPO)
        self.assertTrue(notes.startswith("### Shared\n"))
        self.assertNotIn("### TV", notes)
        self.assertNotIn("### Phone", notes)

    def test_scope_aliases_share_a_section(self):
        notes = rn.build_notes(
            [
                commit("a", "fix(player): a"),
                commit("b", "feat(companion): b"),
                commit("c", "feat(home): c"),
                commit("d", "fix(sync): d"),
                commit("e", "feat(app): e"),
                commit("f", "feat(extensions): f"),
            ],
            REPO,
        )
        headings = [line for line in notes.splitlines() if line.startswith("###")]
        self.assertEqual(headings, ["### TV", "### Phone", "### Shared", "### Extensions"])

    def test_features_come_before_fixes(self):
        notes = rn.build_notes(
            [
                commit("a", "fix(tv): first fix"),
                commit("b", "chore(tv): tidy"),
                commit("c", "feat(tv): new thing"),
            ],
            REPO,
        )
        titles = [line.split("): ", 1)[1] for line in notes.splitlines() if line.startswith("*")]
        self.assertEqual(titles, ["New thing", "First fix", "Tidy"])

    def test_behind_the_scenes_lists_ci_docs_tests_and_dependencies_by_title(self):
        notes = rn.build_notes(
            [
                commit("a", "chore(ci): workflow (#1)"),
                commit("b", "docs: readme"),
                commit("c", "build(deps): bump"),
                commit("d", "ci: lint"),
                commit("e", "test(shared): more tests"),
                commit("f", "Merge branch 'main'"),
                commit("g", "style: format"),
            ],
            REPO,
        )
        lines = notes.splitlines()
        self.assertEqual(lines[0], "### Behind the scenes")
        self.assertEqual(len(lines), 7)
        self.assertNotIn("Merge", notes)

    def test_behind_the_scenes_comes_after_the_app_sections(self):
        notes = rn.build_notes(
            [commit("a", "ci: lint"), commit("b", "feat(tv): x"), commit("c", "fix: y")], REPO
        )
        headings = [line for line in notes.splitlines() if line.startswith("###")]
        self.assertEqual(headings, ["### TV", "### Other", "### Behind the scenes"])

    def test_no_behind_the_scenes_section_without_such_commits(self):
        self.assertNotIn("Behind the scenes", rn.build_notes([commit("a", "feat(tv): x")], REPO))

    def test_each_change_is_one_line_with_a_pr_link(self):
        notes = rn.build_notes([commit("a", "feat(tv): show qualities (#328)")], REPO)
        self.assertEqual(
            notes.splitlines(),
            [
                "### TV",
                f"* [aaaaaaa](https://github.com/{REPO}/commit/{'a' * 40}): Show qualities ([#328](https://github.com/{REPO}/pull/328))",
            ],
        )

    def test_a_change_without_a_pr_number_shows_its_title(self):
        notes = rn.build_notes([commit("a", "feat(tv): no number")], REPO)
        self.assertTrue(notes.splitlines()[1].endswith("): No number"))

    def test_discord_post_has_the_same_lines_and_pr_links(self):
        notes = rn.build_notes([commit("a", "feat(tv): show qualities (#328)")], REPO)
        payload = rn.discord_payload(notes, "alpha", "0.2.0", "a", "https://rel")
        body = payload["components"][0]["components"][2]["content"]
        self.assertEqual(body, notes)
        self.assertIn(f"([#328](https://github.com/{REPO}/pull/328))", body)

    def test_no_scope_or_unknown_scope_goes_in_other_last(self):
        notes = rn.build_notes(
            [commit("a", "feat: something"), commit("b", "fix(weird): x"), commit("c", "feat(tv): y")],
            REPO,
        )
        headings = [line for line in notes.splitlines() if line.startswith("###")]
        self.assertEqual(headings, ["### TV", "### Other"])

    def test_breaking_marker_and_multiple_scopes(self):
        notes = rn.build_notes([commit("a", "feat(tv,phone)!: both apps")], REPO)
        self.assertIn("### TV\n", notes)
        self.assertIn("### Phone\n", notes)


class PreviousTagTest(unittest.TestCase):
    TAGS = ["v0.1.0-alpha", "v0.2.0-beta", "v0.3.0-alpha", "v1.0.0", "v1.0.1", "v0.10.0-alpha", "alpha"]

    def test_picks_newest_earlier_tag_of_the_same_channel(self):
        self.assertEqual(rn.previous_tag("v0.11.0-alpha", self.TAGS), "v0.10.0-alpha")
        self.assertEqual(rn.previous_tag("v0.4.0-beta", self.TAGS), "v0.2.0-beta")
        self.assertEqual(rn.previous_tag("v1.1.0", self.TAGS), "v1.0.1")

    def test_ignores_the_tag_itself(self):
        self.assertEqual(rn.previous_tag("v0.10.0-alpha", self.TAGS), "v0.3.0-alpha")

    def test_first_release_of_a_channel_has_none(self):
        self.assertIsNone(rn.previous_tag("v0.1.0-alpha", self.TAGS))
        self.assertIsNone(rn.previous_tag("v1.0.0", ["v0.7.0-alpha", "v0.9.0-beta", "v1.0.0"]))

    def test_first_beta_starts_from_the_last_alpha(self):
        tags = ["v0.6.0-alpha", "v0.7.0-alpha", "v0.9.0-beta", "v0.10.0-alpha"]
        self.assertEqual(rn.previous_tag("v0.9.0-beta", tags), "v0.7.0-alpha")


class GitTest(unittest.TestCase):
    def test_commits_since_previous_tag_of_the_channel(self):
        with tempfile.TemporaryDirectory() as repo:
            def git(*args):
                subprocess.run(["git", "-C", repo, *args], check=True, capture_output=True)

            git("init", "-q")
            git("config", "user.email", "t@example.com")
            git("config", "user.name", "t")
            git("commit", "-q", "--allow-empty", "-m", "feat(tv): old")
            git("tag", "v0.1.0-alpha")
            git("commit", "-q", "--allow-empty", "-m", "feat(phone): beta only")
            git("tag", "v0.2.0-beta")
            git("commit", "-q", "--allow-empty", "-m", "fix(tv): new")
            git("tag", "v0.3.0-alpha")
            subjects = [s for _, s in rn.commits_for("v0.3.0-alpha", repo)]
            self.assertEqual(subjects, ["fix(tv): new", "feat(phone): beta only"])


class DiscordTest(unittest.TestCase):
    def test_links_point_at_the_release_and_apk(self):
        self.assertEqual(
            rn.release_links(REPO, "alpha", "0.2.0"),
            (
                f"https://github.com/{REPO}/releases/download/v0.2.0-alpha/saikou-neo-alpha-0.2.0.apk",
                f"https://github.com/{REPO}/releases/tag/v0.2.0-alpha",
            ),
        )
        self.assertEqual(
            rn.release_links(REPO, "stable", "1.0.0"),
            (
                f"https://github.com/{REPO}/releases/download/v1.0.0/saikou-neo-1.0.0.apk",
                f"https://github.com/{REPO}/releases/tag/v1.0.0",
            ),
        )

    def test_payload_is_components_v2(self):
        payload = rn.discord_payload("### TV\n* x", "beta", "0.2.0", "https://apk", "https://rel")
        self.assertEqual(payload["flags"], 1 << 15)
        self.assertEqual(set(payload), {"flags", "components"})
        container = payload["components"][0]
        self.assertEqual(container["type"], 17)
        self.assertEqual(container["accent_color"], rn.CHANNEL_COLOURS["beta"])
        texts = [c["content"] for c in container["components"] if c["type"] == 10]
        self.assertEqual(texts, ["## Saikou Neo Beta 0.2.0", "### TV\n* x"])
        buttons = container["components"][-1]["components"]
        self.assertEqual(
            [(b["style"], b["label"], b["url"]) for b in buttons],
            [(5, "Download", "https://apk"), (5, "Release", "https://rel")],
        )

    def test_stable_title_has_no_channel(self):
        payload = rn.discord_payload("x", "stable", "1.0.0", "a", "b")
        self.assertEqual(payload["components"][0]["components"][0]["content"], "## Saikou Neo 1.0.0")

    def test_empty_notes_say_so(self):
        payload = rn.discord_payload("", "alpha", "0.2.0", "a", "b")
        self.assertEqual(payload["components"][0]["components"][2]["content"], rn.NO_CHANGES)

    def test_long_notes_are_cut_at_a_line_with_a_link(self):
        notes = "\n".join(f"* line {i:04d} " + "x" * 60 for i in range(200))
        payload = rn.discord_payload(notes, "alpha", "0.2.0", "a", "https://rel")
        texts = [c["content"] for c in payload["components"][0]["components"] if c["type"] == 10]
        self.assertLessEqual(sum(len(t) for t in texts), 4000)
        body = texts[1]
        self.assertTrue(body.endswith("[See the full notes](https://rel)"))
        kept = body.splitlines()[:-1]
        self.assertTrue(all(line in notes.splitlines() for line in kept if line))


class PostTest(unittest.TestCase):
    def run_post(self, env, opener):
        out = io.StringIO()
        with redirect_stdout(out):
            status = rn.post(
                {"flags": 1}, "alpha", env, opener=opener
            )
        return status, out.getvalue().strip()

    def test_missing_webhook_only_notes(self):
        status, out = self.run_post({"DISCORD_ALPHA_THREAD_ID": "1"}, opener=None)
        self.assertEqual(status, 0)
        self.assertEqual(out, "::notice::DISCORD_RELEASES_WEBHOOK_URL isn't set, so nothing was posted.")

    def test_missing_thread_only_notes(self):
        status, out = self.run_post({"DISCORD_RELEASES_WEBHOOK_URL": "https://hook"}, opener=None)
        self.assertEqual(status, 0)
        self.assertEqual(out, "::notice::DISCORD_ALPHA_THREAD_ID isn't set, so nothing was posted.")

    def test_posts_to_the_thread_with_components(self):
        seen = {}

        def opener(request, timeout):
            seen["url"] = request.full_url
            seen["body"] = json.loads(request.data)
            seen["type"] = request.get_header("Content-type")
            return io.BytesIO(b"{}")

        status, out = self.run_post(
            {"DISCORD_RELEASES_WEBHOOK_URL": "https://hook/1/abc", "DISCORD_ALPHA_THREAD_ID": "42"}, opener
        )
        self.assertEqual(status, 0)
        self.assertEqual(out, "Posted to the alpha thread on Discord.")
        self.assertEqual(seen["url"], "https://hook/1/abc?with_components=true&wait=true&thread_id=42")
        self.assertEqual(seen["body"], {"flags": 1})
        self.assertEqual(seen["type"], "application/json")

    def test_failed_post_only_warns_without_the_url(self):
        def opener(request, timeout):
            raise urllib.error.HTTPError(request.full_url, 400, "Bad Request", None, io.BytesIO(b'{"code": 50035}'))

        status, out = self.run_post(
            {"DISCORD_RELEASES_WEBHOOK_URL": "https://hook/1/secret", "DISCORD_ALPHA_THREAD_ID": "42"}, opener
        )
        self.assertEqual(status, 0)
        self.assertTrue(out.startswith("::warning::Discord post failed: HTTP 400"), out)
        self.assertNotIn("secret", out)


if __name__ == "__main__":
    unittest.main()
