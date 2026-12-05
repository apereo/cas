#!/bin/bash

RED="\e[31m"
GREEN="\e[32m"
YELLOW="\e[33m"
ENDCOLOR="\e[0m"

casVersion=(`cat ./gradle.properties | grep "version" | cut -d= -f2`)
privateRelease="false"
splitRelease="false"
publishingType="AUTOMATIC"

function printgreen() {
  printf "☘️  ${GREEN}$1${ENDCOLOR}\n"
}

function printyellow() {
  printf "⚠️  ${YELLOW}$1${ENDCOLOR}\n"
}

function printred() {
  printf "🚨  ${RED}$1${ENDCOLOR}\n"
}

function clean {
  ./gradlew clean --parallel --no-configuration-cache --no-daemon
  [ $? -ne 0 ] && { printred "Gradle clean task failed"; exit 1; }
}

function snapshot() {
  if [[ "${casVersion}" != *SNAPSHOT* ]] ;
  then
      printred "CAS version ${casVersion} MUST be a SNAPSHOT version"
      exit 1
  fi
  printgreen "Publishing CAS SNAPSHOT artifacts. This might take a while..."
  ./gradlew assemble publish \
    -x test -x javadoc -x check --no-daemon --parallel \
    -DskipAot=true -DpublishSnapshots=true --stacktrace \
    --no-configuration-cache --configure-on-demand \
    -DrepositoryUsername="$REPOSITORY_USER" -DrepositoryPassword="$REPOSITORY_PWD"
  if [ $? -ne 0 ]; then
      printred "Publishing CAS SNAPSHOTs failed."
      exit 1
  fi
}

function uploadSplitRelease {
  local bundleDir="build/nmcp/zip"
  local stagingDir="${bundleDir}/staging"
  local maxBundleMb="${SPLIT_BUNDLE_MAX_MB:-200}"
  local maxBundleKb=$(( maxBundleMb * 1024 ))
  local part=0
  local partKb=0
  local artifactDir artifactKb listFile zipFile name token deploymentId

  rm -rf "${stagingDir}" "${bundleDir}"/cas-part-*.lst "${bundleDir}"/cas-part-*.zip
  mkdir -p "${stagingDir}"
  printgreen "Unzipping ${bundleDir}/aggregation.zip..."
  if ! unzip -q "${bundleDir}/aggregation.zip" -d "${stagingDir}"; then
    printred "Unable to unzip ${bundleDir}/aggregation.zip."
    exit 1
  fi

  printgreen "Splitting the release into bundles of at most ${maxBundleMb} MB..."
  while read -r artifactDir; do
    artifactKb=$(du -sk "${stagingDir}/${artifactDir}" | cut -f1)
    if [[ ${part} -eq 0 || ( $(( partKb + artifactKb )) -gt ${maxBundleKb} && ${partKb} -gt 0 ) ]]; then
      part=$(( part + 1 ))
      partKb=0
    fi
    listFile=$(printf "%s/cas-part-%02d.lst" "${bundleDir}" "${part}")
    echo "${artifactDir}" >> "${listFile}"
    partKb=$(( partKb + artifactKb ))
  done < <(cd "${stagingDir}" && find . -type f -name '*.pom' | sed -e 's#^\./##' -e 's#/[^/]*/[^/]*$##' | sort -u)

  for listFile in "${bundleDir}"/cas-part-*.lst; do
    zipFile="${listFile%.lst}.zip"
    if ! (cd "${stagingDir}" && xargs zip -rq "../$(basename "${zipFile}")" < "../$(basename "${listFile}")"); then
      printred "Unable to create ${zipFile}."
      exit 1
    fi
  done

  if ! diff -q \
      <(cd "${stagingDir}" && find . -type f | sed 's#^\./##' | sort) \
      <(for zipFile in "${bundleDir}"/cas-part-*.zip; do unzip -Z1 "${zipFile}"; done | grep -v '/$' | sort) >/dev/null; then
    printred "The split bundles do not hold exactly the files of ${bundleDir}/aggregation.zip."
    exit 1
  fi
  rm -rf "${stagingDir}" "${bundleDir}"/cas-part-*.lst
  ls -lh "${bundleDir}"/cas-part-*.zip

  if [[ "${publishingType}" == "AUTOMATIC" ]]; then
    printyellow "Each bundle is a separate deployment that publishes on its own once validated."
    printyellow "Use --publishing-type USER_MANAGED to publish all of them together from the Central Portal."
  fi

  token=$(printf "%s:%s" "${REPOSITORY_USER}" "${REPOSITORY_PWD}" | base64 | tr -d '\n')
  for zipFile in "${bundleDir}"/cas-part-*.zip; do
    name="Apereo-CAS-${casVersion}-$(basename "${zipFile}" .zip)"
    printgreen "Uploading ${zipFile} ($(du -h "${zipFile}" | cut -f1)) to Maven Central as ${name}..."
    deploymentId=$(curl --silent --show-error --fail-with-body \
      --retry 3 --retry-delay 30 \
      --request POST \
      --url "https://central.sonatype.com/api/v1/publisher/upload?publishingType=${publishingType}&name=${name}" \
      --header "Authorization: Bearer ${token}" \
      --form "bundle=@${zipFile}")
    if [ $? -ne 0 ]; then
      printred "Uploading ${zipFile} failed: ${deploymentId}"
      exit 1
    fi
    printgreen "Created deployment ${deploymentId} for ${name}"
  done
}

function publish {
    if [[ "${casVersion}" == *SNAPSHOT* ]]; then
        printred "CAS version ${casVersion} cannot be a SNAPSHOT version"
        exit 1
    fi
    printgreen "Publishing CAS releases. This might take a while..."
    printgreen "Publishing type is ${publishingType}"
    if [[ "${splitRelease}" == "true" ]]; then
      printgreen "The release is split into multiple bundles."
      task="nmcpZipAggregation"
    else
      task="publishAggregationToCentralPortal"
    fi
    ./gradlew assemble $task \
      --parallel --no-daemon --no-configuration-cache -x test -x check \
      -DskipAot=true -DpublishReleases=true --stacktrace -DprivateRelease=${privateRelease} \
      -DpublishingType="${publishingType}" \
      -DrepositoryUsername="$REPOSITORY_USER" -DrepositoryPassword="$REPOSITORY_PWD" --info
    if [ $? -ne 0 ]; then
        printred "Publishing Apereo CAS failed."
        exit 1
    fi
    if [[ "${splitRelease}" == "true" ]]; then
      uploadSplitRelease
    fi
    if [[ "${privateRelease}" == "true" ]]; then
        printgreen "This is a private release. Skipping Git tagging and GitHub Release creation."
        exit 0
    fi

    if [[ "$CI" == "true" ]]; then
        git config --global user.email "cas@apereo.org"
        git config --global user.name "Apereo CAS"
    fi

    releaseTag="v${casVersion}"

    printgreen "Removing previous source tree tag ${releaseTag}, if any"
    git tag -d "${releaseTag}" 2>/dev/null
    git push --delete origin "${releaseTag}" 2>/dev/null

    printgreen "Deleting previous GitHub Release for ${releaseTag}, if any"
    gh release delete "${releaseTag}" --cleanup-tag -y --repo "apereo/cas" 2>/dev/null

    printgreen "Tagging the source tree for CAS version ${casVersion}"
    git tag "${releaseTag}" -m "Tagging CAS ${releaseTag} release" && git push origin "${releaseTag}"
    if [ $? -ne 0 ]; then
        printred "Tagging the source tree for CAS version ${casVersion} failed."
        exit 1
    fi

    printgreen "Creating GitHub Release for ${releaseTag}"
    releaseFlags=""
    if [[ "${casVersion}" == *-RC* ]]; then
        releaseFlags="--prerelease"
        printgreen "This is a release candidate, and will be marked as pre-release on GitHub."
    else
        releaseFlags="--latest"
        printgreen "This is a final release, and will be marked as latest on GitHub."
    fi

    currentBranch=$(git branch --show-current)
    if [[ ${currentBranch} == "master" ]]; then
        documentationBranch="development"
    else
        documentationBranch=${currentBranch}
    fi

    changelog=""
    if [[ $casVersion =~ -RC([0-9]+)$ ]]; then
      rc_max=${BASH_REMATCH[1]}

      links=()
      for (( i=1; i<=rc_max; i++ )); do
        links+=( "[RC$i](https://apereo.github.io/cas/${documentationBranch}/release_notes/RC$i.html)" )
      done
      changelog=$(printf '%s\n' "${links[*]// /,}")
    fi

    if [[ -n "${changelog}" ]]; then
      changelog="- Changelog: ${changelog}"
    fi
    
    currentCommit=$(git rev-parse HEAD)
    printgreen "Current commit is ${currentCommit}"

    previousTag=$(git describe --tags --abbrev=0 "${releaseTag}^")
    echo "Looking at commits in range: $previousTag..$releaseTag" >&2

    contributors=$(gh api repos/apereo/cas/compare/$previousTag...$releaseTag \
      --jq '.commits[].author.login // .commits[].commit.author.name' \
      | sort -u \
      | sed 's/.*/- @&/')
    printgreen "Contributors: ${contributors}"
    if [[ -z "${contributors}" ]]; then
      contributors="- No contributors found."
    fi
    
    notes='
# :star: Release Notes

- [Documentation](https://apereo.github.io/cas/${documentationBranch})
- [Commit Log](https://github.com/apereo/cas/commits/${currentCommit})
- [Maintenance Policy](https://apereo.github.io/cas/developer/Maintenance-Policy.html)
- [Release Policy](https://apereo.github.io/cas/developer/Release-Policy.html)
- [Release Schedule](https://github.com/apereo/cas/milestones)
- Changelog: ${changelog}

# :couple: Contributions

Special thanks to the following individuals for their excellent contributions:	

${contributors}
    '

    releaseNotes=$(eval "cat <<EOF $notes")
    echo -e "\nRelease Notes:\n${releaseNotes}\n"
    
    gh release create "${releaseTag}" --notes "${releaseNotes}" \
      --title "${releaseTag}" --draft --verify-tag --repo "apereo/cas" ${releaseFlags} \
      "./support/cas-server-support-shell/build/libs/cas-server-support-shell-${casVersion}.jar#CAS Command-line Shell" 
    if [ $? -ne 0 ]; then
        printred "Creating GitHub Release for CAS version ${casVersion} failed."
        exit 1
    fi
}

function finished {
    printgreen "Done! The release is now automatically published. There is nothing more for you to do. Thank you!"
}

function init {
  case "$(uname -s)" in
      Darwin)
        printgreen "Upgrading gh using Homebrew on macOS..."
        brew update
        [ $? -ne 0 ] && { printred "Updating Homebrew failed"; exit 1; }
        brew upgrade gh
        [ $? -ne 0 ] && { printred "Updating gh failed"; exit 1; }
        ;;
      Linux)
        printgreen "Upgrading gh on Debian/Ubuntu-based Linux..."
        sudo apt update
        [ $? -ne 0 ] && { printred "Updating Linux packages failed"; exit 1; }
        sudo apt install --only-upgrade gh -y
        [ $? -ne 0 ] && { printred "Updating gh failed"; exit 1; }
        ;;
  esac
}

if [[ "${casVersion}" == v* ]]; then
    printred "CAS version ${casVersion} is incorrect and likely a tag."
    exit 1
fi

echo -e "\n"
echo "***************************************************************"
printgreen "Welcome to the release process for Apereo CAS ${casVersion}"
echo -n $(java -version)
echo -e "***************************************************************\n"

if [[ -z $REPOSITORY_USER || -z $REPOSITORY_PWD ]]; then
  printred "Repository username and password are missing."
  printred "Make sure the following environment variables are defined: REPOSITORY_USER and REPOSITORY_PWD"
  exit 1
fi

while (("$#")); do
  case "$1" in
  --private)
    privateRelease="true"
    shift 1
    ;;
  --split)
    splitRelease="true"
    shift 1
    ;;
  --publishing-type)
    publishingType=$2
    shift 2
    ;;
  *)
    echo "Unrecognized option: $1" >&2
    exit 1
    ;;
  esac
done

if [[ "${casVersion}" == *SNAPSHOT* ]]; then
  selection="2"
else
  selection="1"
fi

if [[ "${privateRelease}" == "true" ]]; then
    printgreen "This is a private release..."
fi

case "$selection" in
    1)
        clean
        init
        publish
        finished
        ;;
    2)
        snapshot
        finished
        ;;
    *)
        printred "Unable to recognize selection"
        exit 1
        ;;
esac
exit 0
