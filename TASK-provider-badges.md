https://github.com/orgs/grimmory-tools/discussions/3302#discussioncomment-20360737

https://github.com/grimmory-tools/grimmory/issues/3368

alexhb1 would be happy to review an implementation of this.

Create an implementation, in a new branch, based on the current tip of "develop".

Push into a new wip branch, same way as with the perrypedia-metadata-source branch.

After implementation, draft a pull request description.

Wait for user confirmation before posting that draft or opening up a pull request.

Later on, when this is working, recreate the perrypedia branch on top of it. This is a second step of this task

## Design decision (2026-12-14)

The backend builds the provider URLs and sends them as an additional field in the single-book
endpoint (`GET /api/v1/books/{bookId}`), not the frontend. The links must respect the region
preferences (Amazon and Audible domain) and which providers are enabled. Provider enablement is a
global app setting, there is no per-user provider setting. The frontend only renders what the
server sends.

## Status

- Worktree `../grimmory-upstream-badge-links`, branch `wip-provider-badge-links`, pushed to the
  fork (`origin`). Based on upstream/develop `c9317e480`.
- Implemented as text links built by the backend (see the design decision). Provider icons are
  out of scope for this PR, see "Icons (follow-up)" below.
- Tests: backend `ProviderLinkServiceTest`, `BookServiceTest`, `BookServiceDeleteTests`;
  frontend specs for features/metadata, shared/metadata and features/book. Tried against a dev
  copy of the prod dump (book 35 with a dummy Goodreads ID and rating).
- Screenshots: `../grimmory-upstream/local/provider-badge-screenshots/` (git-ignored).
- PR text: `../grimmory-upstream/local/upstream-draft-pr-provider-badge-links.md` (git-ignored).
  Not posted, waiting for the user's confirmation.
- Checks passed 2026-12-14: the frontend steps of `just ui check` (typecheck, lint, build, test) and `just api check` (Gradle `check` incl. databaseTest). PR opened 2026-12-15: https://github.com/grimmory-tools/grimmory/pull/3383 (screenshots uploaded through the web UI).
- Clean PR branch: `feat/provider-badge-links` on the fork (worktree `../grimmory-upstream-pr-badge-links`),
  on upstream/develop `c9317e480`, no `TASK*.md`. Commits: `e90eb05b2` (the feature) and, from the
  CodeRabbit review on 2026-12-15, `1fe923dc2` (tests: links reach the returned book, null
  metadata/settings guards, explicit `Predicate` import). Skipped from that review: a rendered-template
  test in the viewer spec, because that spec renders nothing anywhere (components are built with
  `runInInjectionContext`) and a fixture would need all the component's providers. See "Commits after
  the PR is open" below.
- Step two done 2026-12-14: Perrypedia fork branch `wip-develop-badge-links` (worktree
  `../grimmory-upstream-fork-badge-links`) = `feat/provider-badge-links` + the fork commits of
  `wip-develop` minus its Goodreads-only badge commit. Old `wip-develop` is untouched. The
  Perrypedia link in the details page now also shows on books without other provider badges.
  Image `develop-d0f523d44-perrypedia-metadata` is in the registry and pinned in
  `docker-compose.template`. Not yet running in prod (needs `sudo ./deploy.sh` and a restart of
  `grimmory.service`).
- `build.sh` mis-tags builds now: upstream's `v3.6.0` is an ancestor of develop, so the script
  treats the branch as a release line and tags it `perrypedia-metadata` / `v3.6.0-perrypedia-metadata`.
  The 2026-12-14 image was tagged by hand with the develop names instead.
  Fixed 2026-12-15 in `71eecb0af` on the fork branch: a branch counts as a release line only if it
  forked from upstream develop at or before the release tag (checked with a fetch of upstream develop;
  if that fetch fails the build counts as a develop build, which never touches the release tags).
- Prod runs `develop-d0f523d44-perrypedia-metadata` since 2026-12-15 (Jenkins deployed the pushed
  template and restarted the stack). Since then the fork branch got the `71eecb0af` build fix,
  `efc7d3b94` review tests, `12c080b0a` icons and `8b5dba78a` Perrypedia badge; prod runs
  `develop-8b5dba78a-perrypedia-metadata` (2026-12-15, schema unchanged at 151).

## Icons (follow-up, not part of this PR)

Plan if icons are wanted later, as a separate PR after the text links are accepted:

1. Bundle one small SVG per provider (Amazon, Audible, Goodreads, Google Books, Hardcover,
   Ranobedb) as static frontend assets, and add an `iconPath` to each entry of the provider
   registry (`shared/metadata/metadata-providers.ts`). The badge, the search dialog and the
   field editors then read it from one place.
2. Render the icon next to the text label, never instead of it. A provider without an icon
   shows text only. Render monochrome with CSS `mask-image` and `currentColor` so it works in
   the light and dark themes.
3. No runtime fetching: a page view makes no request to any provider. Caching comes from the
   Angular service worker (`ngsw-config.json`) plus hashed asset names; still to check how the
   backend serves static files and which cache headers it sends.
4. Icon source: an openly licensed set (for example Simple Icons, CC0) where it covers a
   provider, a plain letter badge otherwise. The logos are trademarked, and the coverage of that
   set is not checked yet (Hardcover and Ranobedb may be missing).
5. Ask the upstream maintainers first. They said the old icons should be replaced, not restored.

A working baseline of this plan exists on the fork branch only, see "Icon baseline" below.

Rejected alternative: the server fetches each provider's favicon once, stores it in the data
folder and serves it from an endpoint with an ETag. It keeps icons current, but adds an
outbound request at runtime, failure modes (provider down, air-gapped installs), a fixed URL
allowlist against SSRF, and storage and endpoint code for six icons that rarely change.

## Icon baseline (Perrypedia fork branch only, not part of the PR)

Commit `12c080b0a` on `wip-develop-badge-links` shows a text link and an icon, so there is something
concrete to build the upstream icon PR from. What it does:

- `frontend/public/provider-icons/` holds bundled Simple Icons SVGs (CC0) for Goodreads, Audible and
  Google (the Google "G", there is no Google Books glyph), plus a README with the source and the
  trademark remark.
- `MetadataProviderDescriptor` (`shared/metadata/metadata-providers.ts`) gained `iconPath` (bundled
  SVG) and `iconClass` (PrimeIcons). The badge falls back to the generic `pi-book` glyph.
- The badge renders `icon, label, rating, external-link glyph`. The SVG is drawn as a CSS mask
  (`--rating-icon` custom property, `background-color: currentcolor`), so it follows the theme.
- The viewer spec checks which icon each badge gets. Checked by hand on the dev instance (book 35):
  the masks resolve to `/provider-icons/*.svg` with status 200 and nothing is requested from a provider.

Findings for the upstream PR:

- Simple Icons has no Amazon, Hardcover or Ranobedb glyph (Amazon was removed from it over trademark
  rules). Amazon uses the PrimeIcons `pi-amazon` glyph; Hardcover and Ranobedb show the generic book
  glyph. A real icon PR needs a decision on those, and on the trademark question, from the maintainers.
- The Google "G" fills its box and looks heavier than the other glyphs; sizing per icon may be needed.
- The backend answers static files with `Cache-Control: no-store, no-transform`. The Angular service
  worker's lazy `assets` group (`ngsw-config.json`, `/**/*.svg`) should cache the icons anyway; not
  verified offline. Without the service worker every page view refetches them.
- The Perrypedia link is a badge of the same layout since `8b5dba78a` (icon, label, external-link glyph).
  Its favicon is bundled (`provider-icons/perrypedia.png`, the 48x48 frame of the site's `.ico`, fetched
  once while developing), so the page no longer requests it from perrypedia.de. A raster image cannot
  be masked, so it is an `<img>` with the frame the old link already had.
- The image used for the visual check was built locally as `fork-icons-test` (not pushed, not in
  the registry); `grimmory-dev` currently runs it. Prod is untouched.

## Commits after the PR is open

Once a pull request is open, never rewrite its branch. Changes after that, such as review fixes,
go in as their own commits on top (`git push` without `--force`, no amend, no rebase, no squash
locally). Force pushes drop reviewers' comments' anchors and their "viewed" marks, and make it
hard to see what changed since their last look. Upstream squash-merges, so the history is
tidied there. The wip branches follow the PR branch by `git cherry-pick` of the same commits; they
are not rewritten either. If upstream develop moves and a rebase is really needed, merge
`upstream/develop` into the branch instead, or ask first.

## Keeping this task out of the pull request

This file lives in this repository's `tasks/` and is committed here. It must never be part of
the upstream pull request or of the PR branch. Following the Perrypedia convention, the wip
branch carries a copy at its root (force-added, the upstream checkout ignores `TASK*.md`), and
the clean PR branch is cut from the code commits without it. When cutting the PR, check that no
`TASK*.md` and no `tasks/` path is in the diff against upstream/develop.
