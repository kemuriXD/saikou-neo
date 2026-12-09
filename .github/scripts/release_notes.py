#!/usr/bin/env python3
"""Release notes grouped by the part of the app a commit touches, and the
Discord post that shares them.

  release_notes.py notes <tag> --repo owner/name
      Prints the notes for the commits since the channel's last release (for
      the first beta, the last alpha), one line per change: the commit hash, the title and a link to its PR.
  release_notes.py discord --notes FILE --channel alpha --version 0.2.0 --repo owner/name [--dry-run]
      Posts the notes to the channel's Discord thread, or prints the message.

Posting reads DISCORD_RELEASES_WEBHOOK_URL and DISCORD_<CHANNEL>_THREAD_ID.
The release is already out by then, so a missing setting or a failed post
only leaves a notice or a warning.
"""

import argparse
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

# Sections in the order they're shown, and the commit scopes that go in each.
# CONTRIBUTING.md lists the scopes; the rest are older names for the same parts.
SECTIONS = [
    ("TV", {"tv", "player", "home"}),
    ("Phone", {"phone", "companion"}),
    ("Shared", {"shared", "sync", "app"}),
    ("Extensions", {"extensions"}),
]
OTHER = "Other"
LEFT_OUT_TYPES = {"ci", "docs", "test", "build", "style"}
LEFT_OUT_SCOPES = {"ci", "build", "deps"}
TYPE_ORDER = {"feat": 0, "fix": 1}

SUBJECT = re.compile(r"^(?P<type>[a-z]+)(?:\((?P<scopes>[^)]*)\))?!?: (?P<title>.+)$")
TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta))?$")

CHANNEL_COLOURS = {"alpha": 0xE5484D, "beta": 0xF5A524, "stable": 0x30A46C}
NO_CHANGES = "No app changes since the last release."
TEXT_LIMIT = 4000


BEHIND_THE_SCENES = "Behind the scenes"
PR_NUMBER = re.compile(r"\(#(\d+)\)\s*$")


def build_notes(commits, repo):
    """Markdown notes for (sha, subject) pairs given newest first. Each change
    is one line: the commit hash, the title and a link to its PR."""
    sections = {}
    for sha, subject in commits:
        match = SUBJECT.match(subject)
        if not match:
            continue
        kind = match["type"]
        scopes = [s.strip() for s in (match["scopes"] or "").split(",") if s.strip()]
        left_out = kind in LEFT_OUT_TYPES or bool(LEFT_OUT_SCOPES.intersection(scopes))
        if left_out:
            names = [BEHIND_THE_SCENES]
        else:
            names = [name for name, known in SECTIONS if known.intersection(scopes)] or [OTHER]
        title = match["title"][0].upper() + match["title"][1:]
        title = PR_NUMBER.sub(lambda m: f"([#{m[1]}](https://github.com/{repo}/pull/{m[1]}))", title)
        line = f"* [{sha[:7]}](https://github.com/{repo}/commit/{sha}): {title}"
        for name in names:
            sections.setdefault(name, []).append((TYPE_ORDER.get(kind, 2), line))
    blocks = []
    for name in [name for name, _ in SECTIONS] + [OTHER, BEHIND_THE_SCENES]:
        if name in sections:
            lines = [line for _, line in sorted(sections[name], key=lambda item: item[0])]
            blocks.append("\n".join([f"### {name}"] + lines))
    return "\n\n".join(blocks)


def channel_of(tag):
    match = TAG.match(tag)
    return match and (match[4] or "stable")


def previous_tag(tag, tags):
    """The newest version tag of the same channel below this one, or None.

    The first beta has no beta before it, so it starts from the last alpha.
    """
    channel, current = channel_of(tag), TAG.match(tag).groups()[:3]
    version = tuple(int(n) for n in current)

    def newest(of):
        earlier = [
            (tuple(int(n) for n in TAG.match(t).groups()[:3]), t)
            for t in tags
            if channel_of(t) == of and t != tag
        ]
        earlier = [item for item in earlier if item[0] < version]
        return max(earlier)[1] if earlier else None

    found = newest(channel)
    if found is None and channel == "beta":
        found = newest("alpha")
    return found


def commits_for(tag, cwd="."):
    """(sha, subject) pairs, newest first, since the channel's last release."""
    def git(*args):
        return subprocess.run(["git", "-C", cwd, *args], check=True, capture_output=True, text=True).stdout

    previous = previous_tag(tag, git("tag", "--merged", "HEAD", "--list", "v*").split())
    log = git("log", "--no-merges", "--format=%H%x1f%s", f"{previous}..HEAD" if previous else "HEAD")
    return [tuple(line.split("\x1f", 1)) for line in log.splitlines() if line]


def release_links(repo, channel, version):
    """The APK download URL and the release page URL."""
    release = f"v{version}" if channel == "stable" else f"v{version}-{channel}"
    name = f"saikou-neo-{version}.apk" if channel == "stable" else f"saikou-neo-{channel}-{version}.apk"
    base = f"https://github.com/{repo}/releases"
    return f"{base}/download/{release}/{name}", f"{base}/tag/{release}"


def fit(text, limit, release_url):
    if len(text) <= limit:
        return text
    more = f"\n[See the full notes]({release_url})"
    kept = []
    for line in text.splitlines():
        if len("\n".join(kept + [line])) + len(more) > limit:
            break
        kept.append(line)
    return "\n".join(kept).rstrip() + more


def discord_payload(notes, channel, version, apk_url, release_url):
    """A Components v2 webhook message."""
    name = "Saikou Neo" if channel == "stable" else f"Saikou Neo {channel.capitalize()}"
    title = f"## {name} {version}"
    body = fit(notes or NO_CHANGES, TEXT_LIMIT - len(title), release_url)
    buttons = [
        {"type": 2, "style": 5, "label": "Download", "url": apk_url},
        {"type": 2, "style": 5, "label": "Release", "url": release_url},
    ]
    return {
        "flags": 1 << 15,  # IS_COMPONENTS_V2
        "components": [
            {
                "type": 17,
                "accent_color": CHANNEL_COLOURS[channel],
                "components": [
                    {"type": 10, "content": title},
                    {"type": 14, "divider": True, "spacing": 1},
                    {"type": 10, "content": body},
                    {"type": 1, "components": buttons},
                ],
            }
        ],
    }


def post(payload, channel, env, opener=urllib.request.urlopen):
    """Posts to the channel's thread. Always returns 0."""
    webhook = env.get("DISCORD_RELEASES_WEBHOOK_URL")
    thread_var = f"DISCORD_{channel.upper()}_THREAD_ID"
    thread = env.get(thread_var)
    for name, value in (("DISCORD_RELEASES_WEBHOOK_URL", webhook), (thread_var, thread)):
        if not value:
            print(f"::notice::{name} isn't set, so nothing was posted.")
            return 0
    request = urllib.request.Request(
        f"{webhook}?with_components=true&wait=true&thread_id={thread}",
        data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json", "User-Agent": "saikou-neo-release (github.com, 1)"},
        method="POST",
    )
    try:
        opener(request, timeout=30).read()
    except urllib.error.HTTPError as error:
        detail = error.read().decode(errors="replace")[:300]
        error.close()
        print(f"::warning::Discord post failed: HTTP {error.code} {detail}")
        return 0
    except (urllib.error.URLError, OSError) as error:
        print(f"::warning::Discord post failed: {getattr(error, 'reason', error)}")
        return 0
    print(f"Posted to the {channel} thread on Discord.")
    return 0


def main(argv, env):
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    notes = commands.add_parser("notes")
    notes.add_argument("tag")
    notes.add_argument("--repo", required=True)
    discord = commands.add_parser("discord")
    discord.add_argument("--notes", required=True)
    discord.add_argument("--channel", required=True, choices=sorted(CHANNEL_COLOURS))
    discord.add_argument("--version", required=True)
    discord.add_argument("--repo", required=True)
    discord.add_argument("--dry-run", action="store_true")
    args = parser.parse_args(argv)

    if args.command == "notes":
        if not channel_of(args.tag):
            parser.error(f"{args.tag} isn't a version tag")
        print(build_notes(commits_for(args.tag), args.repo) or NO_CHANGES)
        return 0
    with open(args.notes, encoding="utf-8") as file:
        text = file.read().strip()
    apk_url, release_url = release_links(args.repo, args.channel, args.version)
    payload = discord_payload(text, args.channel, args.version, apk_url, release_url)
    if args.dry_run:
        print(json.dumps(payload, indent=2))
        return 0
    return post(payload, args.channel, env)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:], os.environ))
