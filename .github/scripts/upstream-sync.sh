#!/usr/bin/env bash
# Opens a pull request that merges Azahar's newest release into main, if main doesn't have it
# yet. Azahar tags its releases with a number and one or two more, such as 2127.1.1; tags for test
# versions end in alpha, beta or rc and are left out.
#
# Run by .github/workflows/azahar-releases.yml. With DRY_RUN=true it only reports what it would do.
set -euo pipefail

upstream=https://github.com/azahar-emu/azahar.git
base="${BASE:-main}"
dry_run="${DRY_RUN:-false}"

git fetch --quiet origin "$base"
git fetch --quiet --no-tags "$upstream" '+refs/tags/*:refs/upstream-tags/*'

releases="$(git for-each-ref --format='%(refname:lstrip=2)' refs/upstream-tags |
  grep -E '^[0-9]{4}(\.[0-9]+){1,2}$' | sort -V)"
if [[ -z "$releases" ]]; then
  echo "No Azahar release tags found" >&2
  exit 1
fi

current=""
for release in $(sort -rV <<< "$releases"); do
  if git merge-base --is-ancestor "refs/upstream-tags/$release" "origin/$base"; then
    current="$release"
    break
  fi
done

tag="$(tail -1 <<< "$releases")"
if [[ "$tag" == "$current" ]] || git merge-base --is-ancestor "refs/upstream-tags/$tag" "origin/$base"; then
  echo "$base has Azahar ${current:-?}; no newer release"
  exit 0
fi

branch="upstream/$tag"
if git ls-remote --exit-code --heads origin "$branch" > /dev/null; then
  echo "$branch already exists, so its pull request is open or was closed"
  exit 0
fi

git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git checkout --quiet -B "$branch" "origin/$base"
conflicts=""
if ! git merge --quiet --no-edit -m "Merge Azahar $tag" "refs/upstream-tags/$tag"; then
  conflicts="$(git diff --name-only --diff-filter=U)"
  git merge --abort
  # The branch is then Azahar's release as is, and the pull request shows the conflicts.
  git checkout --quiet -B "$branch" "refs/upstream-tags/$tag^{commit}"
fi

if [[ "$dry_run" == true ]]; then
  echo "Would push $branch and open a pull request to merge Azahar $tag into $base."
  if [[ -n "$conflicts" ]]; then
    printf 'The merge conflicts in:\n%s\n' "$conflicts"
  else
    git diff --stat "origin/$base" HEAD | tail -1
  fi
  exit 0
fi

git push --quiet origin "$branch"

body="Azahar released [$tag](https://github.com/azahar-emu/azahar/releases/tag/$tag). This merges it into $base."
if [[ -n "$conflicts" ]]; then
  body+="

The merge conflicts, so this branch is Azahar $tag as released. To resolve it:

\`\`\`sh
git fetch origin
git checkout $branch
git merge origin/$base
# fix the conflicts, then
git commit
git push origin $branch
\`\`\`

Conflicting files:

$(sed 's/^/- `/; s/$/`/' <<< "$conflicts")"
else
  body+="

The Android build runs on this branch; its APK is attached to the run."
fi
body+="

After merging and testing it, tag the merge commit \`$tag-romm.1\` to publish a release."

gh pr create --repo "$GITHUB_REPOSITORY" --base "$base" --head "$branch" \
  --title "Merge Azahar $tag" --body "$body"

if [[ -z "$conflicts" ]]; then
  gh workflow run android.yml --repo "$GITHUB_REPOSITORY" --ref "$branch"
fi
