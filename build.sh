#!/bin/sh -ex

# Builds this fork's Docker image and, when run as the "jenkins" user (or with
# --force), pushes it to the local zot registry only - no GHCR push here, see
# AGENTS.md for why. Mirrors the sibling jenkins-master repo's build.sh shape
# (push gate, --force override), simplified for this repo's needs: no
# base-image-rewrite logic, since this isn't Jenkins's own image.
#
# Tags depend on what the checked-out branch is based on. A branch that
# forked from upstream develop at or before the latest upstream release tag
# (e.g. the wip-3.5.1 release line) gets the floating "perrypedia-metadata" tag plus a version-pinned
# "<version>-perrypedia-metadata" tag - the one the deploy repo pins. A branch
# forked from develop after that tag (e.g. wip-develop, based on upstream's
# unreleased develop, even though it contains the tag) gets "develop-perrypedia-metadata" plus a commit-pinned
# "develop-<short-sha>-perrypedia-metadata" tag instead, and must never
# overwrite the release tags: a release tag has to mean released code. The
# release version is auto-detected (the latest vX.Y.Z tag upstream) rather
# than passed in; pass an explicit version as an argument to override it, in
# which case the branch is treated as a release line.

FORCE=false
if [ "$1" = "--force" ]
then
    FORCE=true
    shift
fi

HERE=$(dirname $(realpath $0))

UPSTREAM_VERSION=${1:-}
if [ -z "${UPSTREAM_VERSION}" ]
then
    UPSTREAM_VERSION=$(git ls-remote --tags --refs https://github.com/grimmory-tools/grimmory.git \
        | sed 's#.*refs/tags/##' \
        | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' \
        | sort -V \
        | tail -1)
fi
DOCKER_REGISTRY=${DOCKER_REGISTRY:-registry.raven-alioth.ts.net}
DOCKER_IMAGE_NAME=digital-library/grimmory

docker buildx build \
       --platform linux/amd64 \
       -t grimmory:local \
       --load \
       ${HERE}

RELEASE_LINE=false
if [ -n "${1:-}" ]
then
    RELEASE_LINE=true
elif [ -n "${UPSTREAM_VERSION}" ]
then
    # The sha the release tag points at (peeled when the tag is annotated).
    RELEASE_SHA=$(git ls-remote --tags https://github.com/grimmory-tools/grimmory.git \
        "refs/tags/${UPSTREAM_VERSION}" "refs/tags/${UPSTREAM_VERSION}^{}" \
        | tail -1 | cut -f1)
    # Containing the release tag is not enough: once a release is an ancestor
    # of upstream's develop, a develop-based branch contains it too. A release
    # line is a branch that forked from develop at or before the release tag, so
    # the point where it left upstream develop must not be newer than the tag.
    # If upstream develop cannot be fetched the branch is treated as a develop
    # build, which never touches the release tags.
    if [ -n "${RELEASE_SHA}" ] \
        && git -C "${HERE}" merge-base --is-ancestor "${RELEASE_SHA}" HEAD 2>/dev/null \
        && git -C "${HERE}" fetch --quiet https://github.com/grimmory-tools/grimmory.git develop 2>/dev/null
    then
        FORK_POINT=$(git -C "${HERE}" merge-base HEAD FETCH_HEAD 2>/dev/null || true)
        if [ -n "${FORK_POINT}" ] && git -C "${HERE}" merge-base --is-ancestor "${FORK_POINT}" "${RELEASE_SHA}" 2>/dev/null
        then
            RELEASE_LINE=true
        fi
    fi
fi

if [ "${RELEASE_LINE}" = "true" ]
then
    TAGS="perrypedia-metadata"
    [ -n "${UPSTREAM_VERSION}" ] && TAGS="${TAGS} ${UPSTREAM_VERSION}-perrypedia-metadata"
else
    TAGS="develop-perrypedia-metadata develop-$(git -C "${HERE}" rev-parse --short HEAD)-perrypedia-metadata"
fi

for tag in ${TAGS}
do
    docker tag grimmory:local ${DOCKER_REGISTRY}/${DOCKER_IMAGE_NAME}:${tag}
done

# grimmory:local is only a build-time handle; drop it so the image is known
# only by its registry tags.
docker rmi grimmory:local

if [ "$(id -un)" = "jenkins" ] || [ "${FORCE}" = "true" ]
then
    for tag in ${TAGS}
    do
        docker push ${DOCKER_REGISTRY}/${DOCKER_IMAGE_NAME}:${tag}
    done
else
    echo " ---> Not running as jenkins user, skipping docker push (tags built locally: ${TAGS})"
fi
