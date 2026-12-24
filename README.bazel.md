# Developer guide

This repo is built with [Bazel](https://bazel.build) (bzlmod) and Kotlin. Use
[bazelisk](https://github.com/bazelbuild/bazelisk) so the pinned Bazel version
in `.bazelversion` is used automatically.

## Setup

The repo uses [bazel_env.bzl](https://github.com/buildbuddy-io/bazel_env.bzl)
to expose dev tools (buildifier, buildozer, gazelle, format) as ordinary
commands. With [direnv](https://direnv.net/docs/installation.html):

```sh
direnv allow
bazel run //tools:bazel_env   # first run only
```

Without direnv, invoke the same tools through `bazel run`.

## Commands

| Task | Command |
| --- | --- |
| Build | `bazel build //...` |
| Test | `bazel test //...` |
| Lint (ktlint) | `bazel build --config=lint //...` |
| Format | `format` (or `format path/to/file`) |
| Check formatting | `buildifier -mode=check -lint=warn -r MODULE.bazel BUILD.bazel tools src` |
| Regenerate BUILD files | `bazel run //tools:gazelle` |
| Re-pin Maven deps | `bazel run @maven//:pin` (or `tools/repin`) |

## Pre-commit hook

```sh
git config core.hooksPath githooks
```

Formats staged files on commit.

## CI

- `test` — build, test, lint, formatting on PRs and pushes to main
- `publish-snapshot` — merge to main publishes a snapshot
- `release` — manual dispatch publishes a signed release; see
  [README.md](README.md#releasing)

## Publishing

Requires the `CENTRAL_USERNAME`/`CENTRAL_PASSWORD` secrets (a Central Portal
user token) and, for releases, `GPG_PRIVATE_KEY`. To publish locally for
inspection:

```sh
bazel run //:publish --define "maven_repo=file://$(pwd)/repository"
```
