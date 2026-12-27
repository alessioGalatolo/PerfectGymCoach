---
name: release
description: Release a new version of Elevate Fitness - bump versions, squash-merge dev into main, write release notes, build signed AABs (Play Store) and APKs (GitHub), and publish the GitHub pre-release.
argument-hint: "[version, e.g. 0.1.6 or 0.2.0; default: next patch]"
disable-model-invocation: true
---

# Release a new version

Requested version: `$ARGUMENTS` (if empty, bump the last number of the current `versionName`).

Run everything from the repository root. `S=.claude/skills/release/scripts`. Below, `X` is the new version without the `v`.

Rules:
- Stop at the first failure and report it. Never work around a failed check, force push, or skip a signature check.
- Never read, print or ask for the keystore password. Only the scripts touch it.
- Use `git -c credential.helper='!gh auth git-credential' push ...` for pushes (the default askpass needs a desktop prompt).
- The laptop has little RAM: never run two Gradle builds at once, or Gradle next to an emulator. If an emulator is running, ask the user to close it.

## 1. Check that everything is ready

```bash
$S/preflight.sh X
```

It changes nothing except fetching from origin. Fix or report every `FAIL`:
- Signing not set up: the user must run `.claude/skills/release/scripts/setup-signing.sh` in their own terminal (it asks for the password).
- GitHub login: the user must run `gh auth login -h github.com`.
- Uncommitted changes: ask what to do with them, do not commit them in the version bump.

Note the `RELEASED=` line: the commit of `dev` that was released last. `RELEASED..dev` is what is new. (`main..dev` is wrong: `main` only has squashed commits, so it also lists older releases.)

If `app/schemas` or `ExerciseDataMigrator.kt` changed in that range, ask the user whether the instrumented migration tests were run, and offer to run them (command in `CLAUDE.md`, on an emulator only).

Then check that tests pass and that both release variants get through R8, before anything is public:

```bash
./gradlew :app:testDebugUnitTest :app:minifyReleaseWithR8 :wear:minifyReleaseWithR8 -x :app:uploadCrashlyticsMappingFileRelease
```

(Keep the `-x`: without it, R8 also uploads its mapping to Crashlytics. Use a background command: R8 takes minutes.)

## 2. Write the release notes

Write them before publishing anything, to files in the scratchpad directory. Read the commits (`git log --reverse --no-merges RELEASED..dev`, with bodies) and look at the diffs wherever a subject is not enough to explain what a user will notice.

**GitHub notes** (`github-notes.md`): follow the structure, tone and level of detail of [notes-example.md](notes-example.md):
- `# Elevate Fitness vX`, then `## ✨ New` (paragraphs that start with a bold name), `## 🔧 Improvements` and `## 🐛 Fixes` (bullets). Leave out empty sections.
- Write for users: what changed for them and where to find it, not how it was coded. Say when something needs a certain device, Android or Wear OS version, or has to be turned on.
- Group related commits in one entry. Leave out fixes for bugs that were introduced after the last release (users never saw them) and changes that only matter to developers; library updates and cleanup get one line at the end of the fixes.
- Do not claim anything the code does not confirm.

**Play Store notes** (`play-notes.txt`): the highlights only, plain text without markdown, in English and Italian, at most 500 characters per language (count them, without the tags):

```
<en-US>
...
</en-US>
<it-IT>
...
</it-IT>
```

## 3. Ask for the go-ahead

Show the user the new version and version codes, both sets of notes in full, and what happens next: push `dev`, squash-merge it into `main`, publish the GitHub pre-release. Wait for their approval and apply their edits. This is the only planned stop: after it, continue to the end.

## 4. Bump and commit

```bash
$S/bump.sh X
git commit -m "Version bump" app/build.gradle.kts wear/build.gradle.kts
```

`bump.sh` sets both `versionName`s and gives the phone and the watch the next two version codes (the watch is always the higher one, they can't be equal on the Play Store).

## 5. Squash and merge into main

If preflight printed `SYNC=needed`, `main` has the last squash commit but `dev` never merged it, so the PR would show false conflicts. Preflight has already checked that `main` has exactly the content of `RELEASED`, so nothing is lost by keeping the files of `dev`:

```bash
git merge -s ours origin/main -m "Merge branch 'main' into dev"
```

Never use `-s ours` in any other case.

Then push `dev`, open the PR and squash it. The PR and commit title is `vX: <a few words on the highlights>`; the commit body is the list of commits, as in earlier releases:

```bash
git log --reverse --no-merges --format='* %s%n' RELEASED..dev ^origin/main > <scratchpad>/squash-body.md
git -c credential.helper='!gh auth git-credential' push origin dev
gh pr create --base main --head dev --title "vX: ..." --body-file <scratchpad>/github-notes.md
gh pr merge <number> --squash --subject "vX: ... (#<number>)" --body-file <scratchpad>/squash-body.md
```

Do not pass `--delete-branch`: `dev` stays. Then update the local `main` and check that it is identical to `dev`:

```bash
git fetch origin && git switch main && git merge --ff-only origin/main && git diff --exit-code --stat dev main
```

## 6. Build and sign

On `main`, because the commit is embedded in the build:

```bash
$S/build-signed.sh X
```

Run it in the background: it is a full release build. It also uploads the R8 mapping to Crashlytics, which is wanted for a release. It signs the files, then checks versions, alignment and that the certificate is the one of the earlier releases. Results (ignored by git):

| For | Files |
| --- | --- |
| Play Store | `app/release/ElevateFitness-vX-app-release.aab`, `wear/release/ElevateFitness-vX-wear-release.aab` |
| GitHub | `app/release/ElevateFitness-vX-app-release.apk`, `wear/release/ElevateFitness-vX-wear-release.apk` |

## 7. Publish the GitHub release

```bash
gh release create vX \
  app/release/ElevateFitness-vX-app-release.apk \
  wear/release/ElevateFitness-vX-wear-release.apk \
  --target "$(git rev-parse main)" --title "vX-beta" --prerelease \
  --notes-file <scratchpad>/github-notes.md
gh release view vX --json url,name,isPrerelease,targetCommitish,assets
```

The tag is `vX`, only the title has `-beta`. Never attach the AABs.

## 8. Go back to dev

Merge `main` back so that the next release has no conflicts (safe: step 5 checked that the two are identical):

```bash
git fetch origin --tags
git switch dev && git merge -s ours main -m "Merge branch 'main' into dev"
git -c credential.helper='!gh auth git-credential' push origin dev
```

## 9. Report

Give the user the release link, the full paths of the two AABs to upload to the Play Console (the watch one goes to the Wear OS track), and the Play Store notes ready to paste. Uploading to the Play Console is up to them.

## If it stops halfway

Look at what is already done (`git log`, `gh pr list --state all --limit 3`, `gh release view vX`) and go on from there: never bump twice or open a second PR. If the build fails after the merge, fix it on `dev`, merge that with another squash PR and build again; the version can stay the same as long as nothing was uploaded to the Play Console. A version code that was uploaded can't be reused.
