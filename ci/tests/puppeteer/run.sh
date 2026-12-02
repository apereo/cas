#!/bin/bash

PUPPETEER_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" &>/dev/null && pwd)

tmp="${TMPDIR}"
if [[ -z "${tmp}" ]]; then
  tmp="/tmp"
fi
export TMPDIR=${tmp}
echo "Using temp directory: ${TMPDIR}"

# Paths passed as arguments on command line get converted
# by msys2 on windows, in some cases that is good but not with --somearg=file:/${PWD}/ci/...
# so this converts path to windows format
PORTABLE_PWD=${PWD}
PORTABLE_TMPDIR=${TMPDIR}
command -v cygpath >/dev/null && test ! -z "$MSYSTEM"
if [[ $? -eq 0 ]]; then
  PORTABLE_TMPDIR=$(cygpath -w "$TMPDIR")
  PORTABLE_PWD=$(cygpath -w "$PWD")
fi

RED="\e[31m"
GREEN="\e[32m"
YELLOW="\e[33m"
CYAN="\e[36m"
ENDCOLOR="\e[0m"

# Set the default values for the build variables
DEBUG_PORT="5000"
DEBUG_SUSPEND="n"
DAEMON=""
BUILDFLAGS=""
DRYRUN=""
INITONLY="false"
NATIVE_BUILD="false"
NATIVE_RUN="false"
BUILD_SPAWN="background"
QUIT_QUIETLY="false"
DISABLE_LINTER="false"
JFR_ARGS=""
PUPPETEER_BUILD_OVERLAP="${PUPPETEER_BUILD_OVERLAP:-true}"
if [[ "${CI}" == "true" ]]; then
  PUPPETEER_STARTUP_TIMEOUT="${PUPPETEER_STARTUP_TIMEOUT:-300}"
  PUPPETEER_SCRIPT_TIMEOUT="${PUPPETEER_SCRIPT_TIMEOUT:-420}"
else
  PUPPETEER_STARTUP_TIMEOUT="${PUPPETEER_STARTUP_TIMEOUT:-0}"
  PUPPETEER_SCRIPT_TIMEOUT="${PUPPETEER_SCRIPT_TIMEOUT:-0}"
fi
PUPPETEER_MODULES_READY="false"
pendingBuildPid=""
pendingBuildInstance=""
pendingBuildStartedAt=0

function printcyan() {
  printf "🔷 ${CYAN}$1${ENDCOLOR}\n"
}
function printgreen() {
  printf "☘️  ${GREEN}$1${ENDCOLOR}\n"
}
function printyellow() {
  printf "⚠️  ${YELLOW}$1${ENDCOLOR}\n"
}
function printred() {
  printf "🔥  ${RED}$1${ENDCOLOR}\n"
}

function downloadAndRunExternalTomcat() {
  local casWebApp="$1"
  shift
  createCasKeystore

  TOMCAT_VERSION=$(cat gradle/libs.versions.toml | grep "^tomcat = " | awk -F"=" '{printf $2}' | tr -d ' "')
  TOMCAT_URL="https://archive.apache.org/dist/tomcat/tomcat-11/v${TOMCAT_VERSION}/bin/apache-tomcat-${TOMCAT_VERSION}.zip"
  INSTALL_DIR="${TMPDIR}/apache-tomcat"
  HTTPS_PORT="8443"

  export CATALINA_HOME="${INSTALL_DIR}/apache-tomcat-${TOMCAT_VERSION}"
  rm -Rf "${CATALINA_HOME}"

  printcyan "Installing Apache Tomcat ${TOMCAT_VERSION} from ${TOMCAT_URL} into ${INSTALL_DIR}"

  rm -rf "${INSTALL_DIR}"
  mkdir -p "${INSTALL_DIR}"
  rm -rf "${TMPDIR}/apache-tomcat"
  mkdir -p "${TMPDIR}/apache-tomcat"

  printcyan "Downloading Apache Tomcat ${TOMCAT_VERSION}..."
  curl -sSL "${TOMCAT_URL}" -o "${TMPDIR}"/apache-tomcat/tomcat.zip
  if [[ $? -ne 0 ]]; then
    printred "Failed to download Apache Tomcat from ${TOMCAT_URL}"
    exit 1
  fi
  printcyan "Unzipping Apache Tomcat found in ${TMPDIR}/apache-tomcat/tomcat.zip"
  rm -rf "${TMPDIR}"/apache-tomcat-${TOMCAT_VERSION}
  unzip -d "$INSTALL_DIR" -o "${TMPDIR}"/apache-tomcat/tomcat.zip >/dev/null 2>&1
  if [[ $? -ne 0 ]]; then
    printred "Failed to unzip Apache Tomcat"
    exit 1
  fi
  rm "${TMPDIR}"/apache-tomcat/tomcat.zip

  SERVER_XML="${CATALINA_HOME}/conf/server.xml"
  printcyan "Using $SERVER_XML"
  printcyan "Using $CAS_KEYSTORE"
  httpsConnector="<Connector port='8443' protocol=\"org.apache.coyote.http11.Http11NioProtocol\" maxThreads=\"150\" SSLEnabled=\"true\">
  <SSLHostConfig><Certificate certificateKeystoreFile=\"${CAS_KEYSTORE}\" certificateKeystorePassword=\"changeit\" type=\"RSA\" /></SSLHostConfig>
  </Connector>"
  printcyan "Adding HTTPS connector to $httpsConnector"
  if [[ "$(uname)" == "Darwin" ]]; then
    SED_I=(-i '')
  else
    SED_I=(-i)
  fi
  sed "${SED_I[@]}" "/<Service name=\"Catalina\">/a\\
    <Connector port='${HTTPS_PORT}'\\
      protocol='org.apache.coyote.http11.Http11NioProtocol' \\
      maxThreads='150' SSLEnabled='true'> \\
        <SSLHostConfig> \\
          <Certificate certificateKeystoreFile='${CAS_KEYSTORE}' certificateKeystorePassword='changeit' type='RSA'/> \\
        </SSLHostConfig> \\
    </Connector>" "$SERVER_XML"
  if [[ $? -ne 0 ]]; then
    printred "Failed to add HTTPS connector to $SERVER_XML"
    exit 1
  fi
  printcyan "Copying $casWebApp to ${CATALINA_HOME}/webapps"
  cp "$casWebApp" "${CATALINA_HOME}/webapps/"
  if [[ $? -ne 0 ]]; then
    printred "Failed to copy CAS web application to Apache Tomcat webapps directory"
    exit 1
  fi
  printcyan "Starting Apache Tomcat ${TOMCAT_VERSION}..."
  rm -Rf "${CATALINA_HOME}/logs/*"
  rm -Rf "${CATALINA_HOME}/temp/*"
  rm -Rf "${CATALINA_HOME}/work/*"
  rm -Rf "${CATALINA_HOME}/webapps/ROOT"
  rm -Rf "${CATALINA_HOME}/webapps/manager"
  rm -Rf "${CATALINA_HOME}/webapps/examples"
  rm -Rf "${CATALINA_HOME}/webapps/docs"
  rm -Rf "${CATALINA_HOME}/webapps/host-manager"

  chmod +x "${CATALINA_HOME}/bin/startup.sh"
  chmod +x "${CATALINA_HOME}/bin/catalina.sh"
  chmod +x "${CATALINA_HOME}/bin/shutdown.sh"

  local opts
  
  for arg in "$@"; do
    case $arg in
    --*=*) kv=${arg#--} ;;
    -D*=*)
      opts="${opts} $arg"
      continue
      ;;
    *) continue ;;
    esac

    key=${kv%%=*}
    val=${kv#*=}
    if [[ $val =~ \$\{([^}]+)\} ]]; then
      varKey=${BASH_REMATCH[1]}
      envKey=$(printf '%s' "$varKey" | tr '[:lower:].-' '[:upper:]_')
      val="${val//${varKey}/${envKey}}"
    fi
    
    envvar=$(printf '%s' "$key" | tr '[:lower:].-' '[:upper:]_')
    envvar=${envvar//./_}
    export "$envvar"="$val"
  done
  export CATALINA_OPTS="${CATALINA_OPTS} ${opts}"
  "${CATALINA_HOME}/bin/startup.sh"
  sleepfor 25
  cat "${CATALINA_HOME}/logs/catalina.out"
}

function sleepfor() {
  if [ -n "$CI" ]; then
    echo "Waiting for task to complete..."
    sleep "$1"
  else
    gum spin --spinner dot --title "Waiting for task to complete..." -- sleep "$1"
  fi
}

function fetchCasVersion() {
  casVersion=($(cat "$PWD"/gradle.properties | grep "version" | cut -d= -f2))
  echo -e -n "Running Puppeteer tests for Apereo CAS Server: ${casVersion}\n"
}

function parseArguments() {
  while (("$#")); do
    case "$1" in
    --scenarios)
      shift 1
      cmd="./gradlew -x check -x test -x javadoc --quiet --build-cache --configure-on-demand --parallel puppeteerScenarios"
      json="$(eval "$cmd")"
      echo "$json" | jq
      echo "$json" | jq -r '"Total Scenarios: \(length)"'
      exit 0
      ;;
    --jfr)
      JFR_ARGS="-DCAS_APP_STARTUP=jfr -XX:StartFlightRecording:filename=startup-$(date +%Y%m%d-%H%M%S).jfr,duration=90s,settings=profile,disk=true,dumponexit=true"
      shift 1
      ;;
    --qq)
      QUIT_QUIETLY="true"
      shift 1
      ;;
    --nbr)
      NATIVE_RUN="true"
      NATIVE_BUILD="true"
      QUIT_QUIETLY="true"
      shift 1
      ;;
    --nr | --native-run)
      NATIVE_RUN="true"
      shift 1
      ;;
    --native | --graalvm | --nb)
      NATIVE_BUILD="true"
      shift 1
      ;;
    --scenario | --sc)
      scenario="$2"
      shift 2
      ;;
    --dependencyInsight | --di)
      DEP_INSIGHT="$2"
      shift 2
      ;;
    --install-puppeteer | --install | --i)
      INSTALL_PUPPETEER="true"
      shift 1
      ;;
    --debug | --d | --g)
      DEBUG="true"
      shift 1
      ;;
    --debug-port | --port)
      DEBUG_PORT="$2"
      shift 2
      ;;
    --debug-suspend | --suspend | --s)
      DEBUG_SUSPEND="y"
      shift 1
      ;;
    --rebuild | --build | --b)
      REBUILD="true"
      shift 1
      ;;
    --dry-run | --y | --dry)
      DRYRUN="true"
      shift 1
      ;;
    --bo | -bo)
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      shift 1
      ;;
    --hol | -hol)
      export HEADLESS="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DISABLE_LINTER="true"
      shift 1
      ;;
    --hoy)
      export HEADLESS="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DRYRUN="true"
      shift 1
      ;;
    --ho | -ho)
      export HEADLESS="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      shift 1
      ;;
    --hr | -hr)
      export HEADLESS="true"
      RERUN="true"
      DISABLE_LINTER="true"
      shift 1
      ;;
    --hd | --hdo | --hod | --doh)
      export HEADLESS="true"
      DEBUG="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      shift 1
      ;;
    --hb | -hb)
      export HEADLESS="true"
      REBUILD="true"
      shift 1
      ;;
    --bod | --dob)
      REBUILD="true"
      DEBUG="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      shift 1
      ;;
    --hbod | -hbod | --hbdo)
      export HEADLESS="true"
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DEBUG="true"
      shift 1
      ;;
    --hboy)
      export HEADLESS="true"
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DRYRUN="true"
      shift 1
      ;;
    --hbo | -hbo)
      export HEADLESS="true"
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      shift 1
      ;;
    --headless | --h)
      export HEADLESS="true"
      shift 1
      ;;
    --rerun | --resume | --r)
      RERUN="true"
      DISABLE_LINTER="true"
      shift 1
      ;;
    --bogy | --boyd | --body)
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DRYRUN="true"
      DEBUG="true"
      shift 1
      ;;
    --boy | -boy)
      REBUILD="true"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DRYRUN="true"
      shift 1
      ;;
    --initonly | --io)
      REBUILD="false"
      BUILDFLAGS="${BUILDFLAGS} --offline"
      DRYRUN="true"
      INITONLY="true"
      export HEADLESS="true"
      shift 1
      ;;
    --nolint | --no-lint | --nol | --nl)
      DISABLE_LINTER="true"
      shift 1
      ;;
    *)
      BUILDFLAGS="${BUILDFLAGS} $1"
      shift 1
      ;;
    esac
  done
}

function validateScenario() {
  if [[ -z "$scenario" ]]; then
    printred "Missing scenario name for the test"
    exit 1
  fi
  if [[ ! -d "${scenario}" ]]; then
    printred "Scenario ${scenario} doesn't exist."
    exit 1
  fi

  echo -e "******************************************************"
  printgreen "Scenario: ${scenario}"
  if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
    printcyan "Running Graal VM native image CAS build"
    echo "GRAALVM_HOME: $GRAALVM_HOME"
    java --version
  fi
  echo -e -n "Node version: " && node --version
  echo -e "******************************************************\n"

  config="${scenario}/script.json"
  echo "Using scenario configuration file: ${config}"
  jq '.' "${config}" -e >/dev/null
  if [ $? -ne 0 ]; then
    printred "Failed to parse scenario configuration file ${config}"
    exit 1
  fi

  scenarioEnabled=$(jq -j '.enabled // empty' "${config}")
  if [[ "${scenarioEnabled}" == "false" ]]; then
    printred "Test scenario ${scenario##*/} is not enabled. Review the scenario configuration at ${config} and re-enable the test."
    exit 0
  fi
     
  requiredEnvVars=$(jq -j '.conditions.env // empty' "${config}")
  if [[ ! -z ${requiredEnvVars} ]]; then
    echo "Checking for required environment variables"
    for e in ${requiredEnvVars//,/ }; do
      if [[ -z "${!e}" ]]; then
        printred "Required environment variable ${e} is not set; skipping test execution."
        if [[ "${CI}" == "true" && ! -d ~/.npm ]]; then
          # creating folder so setup-node post action cleanup doesn't bomb out
          mkdir ~/.npm
        fi
        exit 0
      fi
    done
  fi

  docker info >/dev/null 2>&1
  dockerInstalled=$?

  dockerRequired=$(jq -j '.conditions.docker // empty' "${config}")
  if [[ "${dockerRequired}" == "true" ]]; then
    printgreen "Checking if Docker is available..."
    if [[ "$CI" == "true" && "${RUNNER_OS}" != "Linux" ]]; then
      printyellow "Not running test in CI that requires Docker, because non-linux GitHub runner can't run Docker."
      exit 0
    fi

    if [[ $dockerInstalled -ne 0 ]]; then
      printred "Docker engine is not running. Skipping running test since the test requires Docker."
      exit 1
    fi
    if [[ "$CI" == "true" ]]; then
      printgreen "Docker engine is available"
      docker --version
    fi
  fi

  runsOn=$(jq -r '.conditions.runsOn // empty' "${config}")
  if [[ -n "${runsOn}" ]]; then
    read -r runsOnDay runsOnStart runsOnEnd <<< "${runsOn}"

    allowedDayNum=""
    for (( i=0; i<${#runsOnDay}; i++ )); do
      case "${runsOnDay:i:1}" in
        M) allowedDayNum+="1 " ;;
        T) allowedDayNum+="2 " ;;
        W) allowedDayNum+="3 " ;;
        R) allowedDayNum+="4 " ;;
        F) allowedDayNum+="5 " ;;
        S) allowedDayNum+="6 " ;;
        U) allowedDayNum+="7 " ;;
      esac
    done
    allowedDayNum="${allowedDayNum% }" 

    currentDayNum=$(TZ=UTC date +%u)
    currentHour=$(TZ=UTC date +%H)
    currentHour=$((10#$currentHour))

    is_in_list() {
      local needle="$1"; shift
      local haystack="$*"
      [[ " $haystack " == *" $needle "* ]]
    }

    prev_day() {
      local d="$1"
      (( d == 1 )) && echo 7 || echo $((d - 1))
    }

    to_24h() {
      local t="$1"
      local h="${t//[^0-9]/}"
      h=$((10#$h))
      if [[ "$t" == *pm* && "$h" -ne 12 ]]; then
        h=$((h + 12))
      elif [[ "$t" == *am* && "$h" -eq 12 ]]; then
        h=0
      fi
      echo "$h"
    }

    startHour="$(to_24h "${runsOnStart}")"
    endHour="$(to_24h "${runsOnEnd}")"

    printcyan "Current UTC day number is ${currentDayNum} and current hour is ${currentHour}. Allowed day is [${allowedDayNum}] and allowed hours are between ${startHour} and ${endHour}."

    allowed=false

    if (( startHour == endHour )); then
      if is_in_list "${currentDayNum}" ${allowedDayNum}; then
        allowed=true
      fi

    elif (( startHour < endHour )); then
      if is_in_list "${currentDayNum}" ${allowedDayNum} && (( currentHour >= startHour && currentHour < endHour )); then
        allowed=true
      fi

    else
      if (( currentHour >= startHour )) && is_in_list "${currentDayNum}" ${allowedDayNum}; then
        allowed=true
      elif (( currentHour < endHour )) && is_in_list "$(prev_day "${currentDayNum}")" ${allowedDayNum}; then
        allowed=true
      fi
    fi

    if [[ "${allowed}" == true ]]; then
      printgreen "Current UTC time is within the allowed window (Day: ${runsOnDay}, ${runsOnStart}-${runsOnEnd})."
    else
      printyellow "Test scenario ${scenario##*/} is configured to only run on ${runsOnDay} between ${runsOnStart}-${runsOnEnd} UTC."
      exit 0
    fi
  fi

  buildDockerImage=$(jq -j '.requirements.docker.build // empty' "${config}")
  if [[ "${buildDockerImage}" == "true" && $dockerInstalled -ne 0 ]]; then
    printred "Docker engine is not running. The test is unable to build a Docker image."
    exit 1
  fi

  launchEnabled=$(jq -j 'if .requirements.launch.enabled == "" or .requirements.launch.enabled == null or .requirements.launch.enabled == true then true else false end' "${config}")
  aotEnabled=$(jq -j 'if .requirements.aot.enabled == "" or .requirements.aot.enabled == null or .requirements.aot.enabled == true then true else false end' "${config}")

  scenarioName=${scenario##*/}
  enabled=$(jq -j '.enabled' "${config}")
  if [[ "${enabled}" == "false" ]]; then
    printyellow "Test scenario ${scenarioName} is not enabled. \nReview the scenario configuration at ${config} and re-enable the test."
    exit 0
  fi

  nodeArgs=$(jq -j '.requirements.node.args // empty' "${config}")
  
  export SCENARIO="${scenarioName}"
  export SCENARIO_PATH="${scenario}"
  export SCENARIO_FOLDER=$(cd -- "${SCENARIO_PATH}" &>/dev/null && pwd)

  scriptPath="${scenario}/script.js"
}

function prepareScenario() {
  if [[ "${CI}" == "true" ]]; then
    printgreen "DEBUG flag is turned off while running CI"
    DEBUG=""

    printgreen "Creating configuration directories.."
    sudo mkdir -p /etc/cas/config
    sudo mkdir -p /etc/cas/static
    sudo mkdir -p /etc/cas/saml
    sudo mkdir -p /etc/cas/services
    sudo mkdir -p /etc/cas/oidc
    sudo chmod -R 777 /etc/cas
    ls -al /etc/cas
  fi

  if [[ "${RERUN}" == "true" ]]; then
    REBUILD="false"
  fi

  if [[ "${INITONLY}" == "true" ]]; then
    REBUILD="false"
  fi

  if [[ "${CI}" == "" || "${CI}" == "false" ]]; then
    BUILD_SPAWN="foreground"
  fi

  if [[ "${NATIVE_BUILD}" == "true" ]]; then
    REBUILD="true"
    BUILD_SPAWN="foreground"
  fi

  if [[ "${DRYRUN}" == "true" ]]; then
    printyellow "Skipping execution of test scenario while in dry-run/initialize-only mode."
  fi

  random=$(openssl rand -hex 8)

  if [[ "${RERUN}" != "true" ]]; then
    echo "Creating overlay work directory"
    rm -Rf "${PUPPETEER_DIR}/overlay"
    mkdir "${PUPPETEER_DIR}/overlay"
  fi

  if [[ "${BUILD_SPAWN}" != "background" || "${PUPPETEER_BUILD_OVERLAP}" != "true" ]]; then
    preparePuppeteerModules
  fi

  createCasKeystore
}

function preparePuppeteerModules() {
  if [[ "${PUPPETEER_MODULES_READY}" == "true" ]]; then
    return 0
  fi
  if [[ ! -d "${PUPPETEER_DIR}/node_modules/puppeteer" || "${INSTALL_PUPPETEER}" == "true" ]]; then
    printgreen "Installing Puppeteer..."
    rm -Rf "${PUPPETEER_DIR}/node_modules" >/dev/null 2>&1 || true
    rm -Rf "${PUPPETEER_DIR}/package-lock.json" >/dev/null 2>&1 || true
    cd "$PUPPETEER_DIR"
    npm install --fetch-timeout 5000 --fetch-retries 3 --fetch-retry-maxtimeout 30000 --no-audit
    cd -
  else
    printgreen "Using existing Puppeteer modules..."
  fi
  installPuppeteerBrowser

  if [[ "${DISABLE_LINTER}" == "false" ]]; then
    printgreen "Running ESLint on scenario [${scenarioName}] from ${PUPPETEER_DIR}..."
    pushd "$PUPPETEER_DIR" || exit 1
    npx eslint "./scenarios/${SCENARIO}/script.js"
    if [ $? -ne 0 ]; then
      printred "Found linting errors; unable to run the scenario [${scenarioName}]"
      printred "Please run: npx eslint --fix ${scriptPath}"
      exit 1
    fi
    echo ./scenarios/"${SCENARIO}"/script.json jq >/dev/null
    if [ $? -ne 0 ]; then
      printred "Found linting errors in scenario configuration; unable to run the scenario [${scenarioName}]"
      exit 1
    fi
    popd || exit 1
  fi
  PUPPETEER_MODULES_READY="true"
}

function installPuppeteerBrowser() {
  pushd "$PUPPETEER_DIR" >/dev/null || exit 1
  local attempt
  for attempt in 1 2 3; do
    if npx --no-install puppeteer browsers install chrome >/dev/null; then
      popd >/dev/null || exit 1
      return 0
    fi
    printyellow "Unable to install the Chrome build Puppeteer expects (attempt ${attempt}); retrying..."
    sleep 5
  done
  popd >/dev/null || exit 1
  printred "Unable to install the Chrome build Puppeteer expects"
  exit 1
}

function startCasBuild() {
  local instance="$1"
  printcyan "Launching build in background to make observing slow builds easier..."
  $BUILD_COMMAND >build.log 2>&1 &
  pendingBuildPid=$!
  pendingBuildInstance="${instance}"
  pendingBuildStartedAt=${SECONDS}
  printcyan "Build of CAS instance #${instance} is running under process id ${pendingBuildPid} and will produce ${targetArtifact}"
}

function awaitCasBuild() {
  if [[ -z "${pendingBuildPid}" ]]; then
    return 0
  fi
  local pid="${pendingBuildPid}"
  local instance="${pendingBuildInstance}"
  local timeoutSeconds=$((PUPPETEER_BUILD_CTR * 60))
  local lastReport=${SECONDS}
  local linesShown=0
  local totalLines
  printcyan "Waiting for build of CAS instance #${instance} under process id ${pid} to finish..."
  while kill -0 "${pid}" >/dev/null 2>&1; do
    if (( SECONDS - pendingBuildStartedAt > timeoutSeconds )); then
      printred "\nBuild is taking too long; it has been running for more than ${PUPPETEER_BUILD_CTR} minutes. Aborting..."
      printred "Build log"
      cat build.log
      printred "Build thread dump..."
      jstack "${pid}" || true
      exit 3
    fi
    if (( SECONDS - lastReport >= 60 )); then
      lastReport=${SECONDS}
      echo -n '.'
      totalLines=$(wc -l <build.log 2>/dev/null || echo 0)
      if (( totalLines > linesShown )); then
        echo
        tail -n +"$((linesShown + 1))" build.log | head -n "$((totalLines - linesShown))"
        linesShown=${totalLines}
      fi
    fi
  done
  wait "${pid}"
  local buildResult=$?
  pendingBuildPid=""
  if [[ ${buildResult} -ne 0 || ! -f "${targetArtifact}" ]]; then
    printred "Failed to build CAS web application. Examine the build output."
    cat build.log
    exit 2
  fi
  printgreen "Background build successful after $((SECONDS - pendingBuildStartedAt)) seconds. Build output was:"
  cat build.log
  rm build.log
  copyCasServerArtifact "${instance}"
}

function killPendingCasBuild() {
  if [[ -n "${pendingBuildPid}" ]] && kill -0 "${pendingBuildPid}" >/dev/null 2>&1; then
    printyellow "Stopping CAS build still running under process id ${pendingBuildPid}"
    kill "${pendingBuildPid}" >/dev/null 2>&1 || true
  fi
}

function copyCasServerArtifact() {
  local instance="$1"
  local reuseNativeArtifact="${2:-false}"
  local casServerArtifact="${casServerArtifacts[$instance]}"
  if [[ "${NATIVE_BUILD}" == "false" && "${NATIVE_RUN}" == "false" ]]; then
    if ! cp "${casWebApplicationFile}" "${casServerArtifact}"; then
      printred "Unable to build or locate the CAS web application file. Aborting test..."
      exit 1
    fi
  elif [[ ${instances} -gt 1 && "${reuseNativeArtifact}" != "true" ]]; then
    if ! cp "${targetArtifact}" "${casServerArtifact}"; then
      printred "Unable to build or locate the CAS native image. Aborting test..."
      exit 1
    fi
    chmod +x "${casServerArtifact}"
  fi
  printcyan "CAS artifact for instance #${instance}: ${casServerArtifact}"

  local dependent
  for ((dependent = instance + 1; dependent <= instances; dependent++)); do
    if [[ ${casServerBuildSources[$dependent]} -eq ${instance} ]]; then
      cp "${casServerArtifact}" "${casServerArtifacts[$dependent]}"
      if [ $? -ne 0 ]; then
        printred "Unable to copy the CAS artifact of instance #${instance} for instance #${dependent}. Aborting test..."
        exit 1
      fi
      if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
        chmod +x "${casServerArtifacts[$dependent]}"
      fi
      printcyan "CAS artifact for instance #${dependent}: ${casServerArtifacts[$dependent]} (same as instance #${instance})"
    fi
  done
}

function stopFailedCasInstance() {
  local instance="$1"
  local pid="$2"
  if [[ -n "${pid}" ]]; then
    kill -9 "${pid}" >/dev/null 2>&1 || true
  fi
  for p in "${processIds[@]}"; do
    kill -9 "${p}" >/dev/null 2>&1 || true
  done
  if [[ "${buildDockerImage}" == "true" ]]; then
    docker rm -f "$(dockerImageNameForInstance "${instance}")" >/dev/null 2>&1 || true
  fi
  if [[ "${serverType:-external}" == "external" ]]; then
    echo "**********************************"
    cat "${CATALINA_HOME}/logs/catalina.out"
    echo "**********************************"
    "${CATALINA_HOME}/bin/shutdown.sh" >/dev/null 2>&1 || true
  fi
}

function waitForCasInstance() {
  local instance="$1"
  local pid="$2"
  shift 2
  local startedAt=${SECONDS}
  local url
  local exitCode
  local remaining
  local probeTimeoutArgs
  local nativeStartupLog="${PUPPETEER_DIR}/overlay/cas-instance-${instance}.log"
  for url in "$@"; do
    printcyan "Checking healthcheck url: ${url}"
    while true; do
      probeTimeoutArgs=()
      if (( PUPPETEER_STARTUP_TIMEOUT > 0 )); then
        remaining=$((PUPPETEER_STARTUP_TIMEOUT - (SECONDS - startedAt)))
        if (( remaining < 1 )); then
          remaining=1
        fi
        probeTimeoutArgs=(--max-time "${remaining}")
      fi
      # The web server answers before the application context has finished starting, while refresh-scoped
      # beans are still being created; a scenario that refreshes the context at that point tears them down
      # under the startup thread. Where the instance's output is captured, wait until it reports ready.
      if [[ ! -f "${nativeStartupLog}" ]] || {
        { [[ "${NATIVE_RUN}" != "true" ]] || grep -q 'Started CasNativeWebApplication in' "${nativeStartupLog}" 2>/dev/null; } &&
          grep -q 'Ready to process requests' "${nativeStartupLog}" 2>/dev/null
      }; then
        if curl -I -k --connect-timeout 10 "${probeTimeoutArgs[@]}" --output /dev/null --silent --fail "${url}"; then
          break
        fi
      fi
      if [[ -n "${pid}" ]] && ! kill -0 "${pid}" >/dev/null 2>&1; then
        wait "${pid}"
        exitCode=$?
        printred "\nCAS instance #${instance} under process id ${pid} exited with code ${exitCode} before ${url} became available."
        stopFailedCasInstance "${instance}" ""
        exit 4
      fi
      if (( PUPPETEER_STARTUP_TIMEOUT > 0 && SECONDS - startedAt > PUPPETEER_STARTUP_TIMEOUT )); then
        printred "\n${url} did not become available within ${PUPPETEER_STARTUP_TIMEOUT} seconds for CAS instance #${instance}."
        stopFailedCasInstance "${instance}" "${pid}"
        exit 4
      fi
      echo -n '.'
      sleep 2
    done
  done
}

function createCasKeystore() {
  overlayDirectory="${PUPPETEER_DIR}/overlay"
  mkdir -p "${overlayDirectory}"
  keystore="${overlayDirectory}/thekeystore"
  public_cert="${overlayDirectory}/server.crt"

  export CAS_KEYSTORE="${keystore}"
  export CAS_CERT="${public_cert}"

  if [[ "${RERUN}" != "true" && "${INITONLY}" != "true" ]]; then
    if [[ -f "${keystore}" ]]; then
      printcyan "Keystore ${keystore} already exists and will not be created again"
    else
      dname="${dname:-CN=cas.example.org,OU=Example,OU=Org,C=US}"
      localdomain="${PUPPETEER_LOCAL_DOMAIN:-example.org}"
      subjectAltName="${subjectAltName:-dns:${localdomain},dns:localhost,dns:host.k3d.internal,dns:host.docker.internal,ip:127.0.0.1}"
      printgreen "Generating keystore ${keystore} for CAS with\nDN=${dname}, SAN=${subjectAltName} ..."
      [ -f "${public_cert}" ] && rm "${public_cert}"
      keytool -genkey -noprompt -alias cas -keyalg RSA -keypass changeit -storepass changeit \
        -keystore "${keystore}" -dname "${dname}" -ext "SAN=$subjectAltName"
      [ -f "${keystore}" ] && echo "Created ${keystore}"
      printgreen "Exporting cert for adding to trust bundles if needed by test"
      keytool -export -noprompt -alias cas -keypass changeit -storepass changeit \
        -keystore "${keystore}" -file "${public_cert}" -rfc
    fi
  fi
}

function readDependencySet() {
  local filter="$1"
  jq -j "${filter} | if type == \"array\" then join(\",\") elif type == \"null\" then empty else . end" "${config}"
}

function dependenciesForInstance() {
  local instance="$1"
  local commonDependencies
  local instanceDependencies
  commonDependencies=$(readDependencySet ".dependencies // empty")
  instanceDependencies=$(readDependencySet ".instance${instance}.dependencies // empty")

  if [[ -n "${commonDependencies}" && -n "${instanceDependencies}" ]]; then
    echo "${commonDependencies},${instanceDependencies}"
  elif [[ -n "${instanceDependencies}" ]]; then
    echo "${instanceDependencies}"
  else
    echo "${commonDependencies}"
  fi
}

function casServerArtifactForInstance() {
  local instance="$1"
  if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
    if [[ ${instances} -gt 1 ]]; then
      echo "$PWD/cas-instance-${instance}"
    else
      echo "${targetArtifact}"
    fi
  elif [[ ${instances} -gt 1 ]]; then
    echo "$PWD/cas-instance-${instance}.${projectType}"
  else
    echo "$PWD/cas.${projectType}"
  fi
}

function nativeFeatureModulesForInstance() {
  jq -r --argjson variation "${element:-[]}" --arg instance "instance$1" '
    [(.properties // [])[], (.[$instance].properties // [])[], $variation[]]
    | map(select(test("^--CasFeatureModule\\.[A-Za-z0-9_.-]+=(true|false)$")
        or startswith("--spring.cloud.gcp.pubsub.emulator-host="))) | join(",")' "${config}"
}

function dockerImageNameForInstance() {
  local instance="$1"
  if [[ ${instances:-1} -gt 1 ]]; then
    echo "cas-${scenarioName}-${instance}"
  else
    echo "cas-${scenarioName}"
  fi
}

function buildAndRun() {
  local reuseNativeArtifacts="false"
  if [[ "${NATIVE_RUN}" == "true" && "${NATIVE_BUILD}" == "false" && "${REBUILD}" != "true" ]]; then
    reuseNativeArtifacts="true"
  fi
  createCasKeystore

  if [[ "${NATIVE_BUILD}" == "false" && "${NATIVE_RUN}" == "false" ]]; then
    serverType=$(jq -j '.server // "tomcat"' "${config}")
    projectType=war
    if [[ $serverType == starter* ]]; then
      projectType=jar
    elif [[ $serverType == external* ]]; then
      serverType=""
    fi
  else
    serverType="native"
  fi
  printgreen "Server type is chosen to be ${serverType:-external}"

  if [[ "${NATIVE_BUILD}" == "false" && "${NATIVE_RUN}" == "false" ]]; then
    casWebApplicationFile="${PWD}/webapp/cas-server-webapp${serverType:+-$serverType}/build/libs/cas-server-webapp${serverType:+-$serverType}-${casVersion}.${projectType}"
  else
    casWebApplicationFile="${PWD}/webapp/cas-server-webapp${serverType:+-$serverType}/build/native/nativeCompile/cas"
  fi

  if [[ ! -f "$casWebApplicationFile" ]]; then
    printcyan "CAS web application at ${casWebApplicationFile} cannot be found. Rebuilding..."
    REBUILD="true"
  fi

  buildScript=$(jq -j '.buildScript // empty' "${config}")
  BUILD_SCRIPT=""
  if [[ -n "${buildScript}" ]]; then
    buildScript="${buildScript//\$\{PWD\}/${PORTABLE_PWD}}"
    buildScript="${buildScript//\$\{SCENARIO\}/${scenarioName}}"
    buildScript="${buildScript//\%\{random\}/${random}}"
    printgreen "Including build script [${buildScript}]"
    BUILD_SCRIPT="-DbuildScript=${buildScript}"
  fi

  if [[ "${NATIVE_BUILD}" == "false" && "${NATIVE_RUN}" == "false" ]]; then
    targetArtifact="./webapp/cas-server-webapp${serverType:+-$serverType}/build/libs/cas-server-webapp${serverType:+-$serverType}-${casVersion}.${projectType}"
  else
    targetArtifact="./webapp/cas-server-webapp${serverType:+-$serverType}/build/${serverType}/nativeCompile/cas"
    if [[ ! -f "$targetArtifact" && "${NATIVE_RUN}" == "false" ]]; then
      NATIVE_BUILD="true"
    fi
  fi
  echo "Target artifact generated by the build: ${targetArtifact}"

  instances=$(jq -j '.instances // 1' "${config}")
  if [[ -z "${instances}" ]]; then
    instances=1
  fi
  if ! [[ "${instances}" =~ ^[0-9]+$ ]] || [[ ${instances} -lt 1 ]]; then
    printred "Invalid number of CAS instances defined: ${instances}"
    exit 1
  fi
  if [[ ${instances} -gt 1 && "${serverType:-external}" == "external" ]]; then
    printred "External server environment can only support 1 instance"
    exit 1
  fi

  instanceDependencyCount=$(jq -j '[to_entries[] | select(.key | test("^instance[0-9]+$")) | select(.value.dependencies? != null)] | length' "${config}")
  if [[ ${instances} -gt 1 || ${instanceDependencyCount} -gt 0 ]]; then
    printcyan "Preparing individual CAS server artifacts for ${instances} instance(s)."
  fi
  if [[ ${instanceDependencyCount} -gt 0 && ("${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "false") ]]; then
    REBUILD="true"
  fi

  casServerArtifacts=()
  casServerDependencies=()
  casServerAotFeatures=()
  casServerBuildSources=()
  lastBuildInstance=1
  for ((c = 1; c <= instances; c++)); do
    casServerDependencies[$c]=$(dependenciesForInstance "$c")
    if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
      casServerAotFeatures[$c]=$(nativeFeatureModulesForInstance "$c")
    fi
    casServerArtifacts[$c]=$(casServerArtifactForInstance "$c")
    casServerBuildSources[$c]=$c
    for ((k = 1; k < c; k++)); do
      if [[ "${casServerDependencies[$k]}" == "${casServerDependencies[$c]}" &&
        "${casServerAotFeatures[$k]}" == "${casServerAotFeatures[$c]}" ]]; then
        casServerBuildSources[$c]=$k
        break
      fi
    done
    if [[ ${casServerBuildSources[$c]} -eq ${c} ]]; then
      lastBuildInstance=$c
    fi
  done
  dependencies="${casServerDependencies[1]}"

  if [[ "${RERUN}" != "true" ]]; then
    for ((c = 1; c <= instances; c++)); do
      dependencies="${casServerDependencies[$c]}"
      casServerArtifact="${casServerArtifacts[$c]}"

      if [[ ${casServerBuildSources[$c]} -ne ${c} ]]; then
        printcyan "CAS instance #${c} has the same dependencies [${dependencies}] as instance #${casServerBuildSources[$c]} and reuses its artifact"
        continue
      fi

      if [[ "${reuseNativeArtifacts}" == "true" ]]; then
        if [[ -x "${casServerArtifact}" ]]; then
          printcyan "Reusing previously built native executable for CAS instance #${c}: ${casServerArtifact}"
          copyCasServerArtifact "${c}" true
          continue
        fi
        REBUILD="true"
      fi

      if [[ "${REBUILD}" == "true" ]]; then
        if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
          DEFAULT_PUPPETEER_BUILD_CTR=45
        else
          DEFAULT_PUPPETEER_BUILD_CTR=20
        fi
        PUPPETEER_BUILD_CTR=${PUPPETEER_BUILD_CTR:-$DEFAULT_PUPPETEER_BUILD_CTR}

        FLAGS=$(echo $BUILDFLAGS | sed 's/ //')
        printgreen "Building CAS instance #${c} found in $PWD for dependencies [${dependencies}] with flags [${FLAGS}]"

        if [[ -d ./webapp/cas-server-webapp${serverType:+-$serverType}/build/libs ]]; then
          rm -rf ./webapp/cas-server-webapp${serverType:+-$serverType}/build/libs
        fi

        WEBAPP_PROJECT=":webapp:cas-server-webapp${serverType:+-$serverType}"
        if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
          BUILD_TASKS="${WEBAPP_PROJECT}:build"
        elif [[ "${projectType}" == "jar" ]]; then
          BUILD_TASKS="${WEBAPP_PROJECT}:bootJar"
        else
          BUILD_TASKS="${WEBAPP_PROJECT}:bootWar"
        fi
        if [[ "${DEP_INSIGHT}" != "" ]]; then
          BUILD_TASKS="${WEBAPP_PROJECT}:dependencyInsight --configuration runtimeClasspath --dependency $DEP_INSIGHT $BUILD_TASKS"
        fi

        if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
          BUILD_TASKS="${BUILD_TASKS} ${WEBAPP_PROJECT}:nativeCompile -DaotSpringActiveProfiles=none"
          local aotFeatureModules="${casServerAotFeatures[$c]}"
          if [[ -n "${aotFeatureModules}" ]]; then
            BUILD_TASKS="${BUILD_TASKS} -DaotFeatureModules=${aotFeatureModules}"
          fi
        fi

        BUILD_COMMAND=$(printf '%s' \
          "./gradlew ${BUILD_TASKS} -DskipErrorProneCompiler=true -DskipSpringBootDevTools=true -DskipNestedConfigMetadataGen=true \
-x check -x test -x javadoc --quiet --build-cache --configure-on-demand --parallel\
${BUILD_SCRIPT:+ $BUILD_SCRIPT}${DAEMON:+ $DAEMON} \
-DcasModules="${dependencies}" --no-watch-fs ${BUILDFLAGS:+ $BUILDFLAGS}")
        printcyan "Executing build command in the ${BUILD_SPAWN}:\n➡️  ${BUILD_COMMAND}"

        if [[ "${NATIVE_BUILD}" == "true" && -z "${BUILD_SCRIPT}" && -x "${targetArtifact}" &&
          "${BUILD_COMMAND}" == "${completedNativeBuildCommand:-}" ]]; then
          printcyan "Reusing the native executable: this variation has the same AOT feature modules and dependencies"
          copyCasServerArtifact "${c}"
          continue
        fi
        rm -rf "${targetArtifact}"

        if [[ "${BUILD_SPAWN}" == "background" ]]; then
          startCasBuild "${c}"
          if [[ "${PUPPETEER_BUILD_OVERLAP}" != "true" || ${c} -lt ${lastBuildInstance} || "${buildDockerImage}" == "true" ]]; then
            awaitCasBuild
          else
            printcyan "Continuing with scenario setup while the build of CAS instance #${c} runs"
          fi
        else
          printcyan "Launching CAS build in the foreground..."
          if ! $BUILD_COMMAND; then
            printred "Failed to build CAS web application. Examine the build output."
            exit 2
          fi
          if [[ ! -e "${targetArtifact}" ]]; then
            printred "Failed to build CAS web application: ${targetArtifact}."
            exit 2
          fi
          if [[ "${NATIVE_BUILD}" == "true" ]]; then
            completedNativeBuildCommand="${BUILD_COMMAND}"
          fi
        fi
      fi

      if [[ "${REBUILD}" != "true" || "${BUILD_SPAWN}" != "background" ]]; then
        copyCasServerArtifact "${c}"
      fi
    done
  fi

  preparePuppeteerModules

  if [[ "${buildDockerImage}" == "true" ]]; then
    for ((c = 1; c <= instances; c++)); do
      dockerImageName=$(dockerImageNameForInstance "$c")
      docker rmi "${dockerImageName}":latest --force >/dev/null 2>&1

      nativeDockerContext=""
      if [[ "${NATIVE_BUILD}" == "true" || "${NATIVE_RUN}" == "true" ]]; then
        nativeDockerContext=$(mktemp -d "${PUPPETEER_DIR}/overlay/native-docker-${c}.XXXXXX")
        dockerContextDirectory="${nativeDockerContext}"
        nativeDockerfile="$PWD/ci/tests/puppeteer/docker/Dockerfile.native"
        if [[ -f "$SCENARIO_FOLDER/docker/Dockerfile.native" ]]; then
          nativeDockerfile="$SCENARIO_FOLDER/docker/Dockerfile.native"
        fi
        cp "${nativeDockerfile}" "$dockerContextDirectory/Dockerfile"
        cp "$PWD/ci/tests/puppeteer/docker/entrypoint.sh" "$dockerContextDirectory/entrypoint.sh"
        cp "${casServerArtifacts[$c]}" "$dockerContextDirectory/cas"
        mkdir -p "$dockerContextDirectory/native-libs"
        for library in "$PWD/webapp/cas-server-webapp-native/build/native/nativeCompile/"*.so "$(dirname "${casServerArtifacts[$c]}")/"*.so; do
          if [[ -f "${library}" ]]; then
            cp "${library}" "$dockerContextDirectory/native-libs/"
          fi
        done
      elif [[ -f "$SCENARIO_FOLDER/docker/Dockerfile" ]]; then
        dockerContextDirectory="$SCENARIO_FOLDER/docker"
      else
        dockerContextDirectory="$PWD/ci/tests/puppeteer/docker"
      fi
      printcyan "Building Docker image ${dockerImageName} for scenario ${scenarioName} via $dockerContextDirectory"

      if [[ -z "${nativeDockerContext}" ]]; then
        cp "${casServerArtifacts[$c]}" "$dockerContextDirectory/cas.${projectType}"
      fi
      cp $keystore "$dockerContextDirectory"

      javaVersion=($(cat $PWD/gradle.properties | grep "sourceCompatibility" | cut -d= -f2))
      printgreen "Using Java version: ${javaVersion} for Docker build"
      buildArguments="--build-arg JAVA_VERSION=${javaVersion} "
      buildArguments+="--build-arg SCENARIO_FOLDER=${SCENARIO_FOLDER} "
      buildArguments+="--build-arg SCENARIO_PATH=${SCENARIO_PATH} "
      buildArguments+="--build-arg SCENARIO=${SCENARIO} "

      environmentVariables=$(jq -j '.environmentVariables // empty | join(";")' "$config")
      IFS=';' read -r -a variables <<<"$environmentVariables"
      for env in "${variables[@]}"; do
        buildArguments+="--build-arg \"$env\" "
      done
      #  ls -al $dockerContextDirectory
      printcyan "Docker build arguments are: $buildArguments"

      docker build \
        $buildArguments \
        --file "$dockerContextDirectory/Dockerfile" \
        -t "${dockerImageName}":latest \
        "$dockerContextDirectory"
      RC=$?
      if [[ -n "${nativeDockerContext}" ]]; then
        rm -rf "${nativeDockerContext}"
      else
        rm "$dockerContextDirectory/cas.${projectType}"
        rm "$dockerContextDirectory/thekeystore"
      fi
      if [ $RC -ne 0 ]; then
        printred "Unable to build CAS Docker image."
        exit 2
      fi
      docker images --filter "reference=${dockerImageName}"
      printgreen "Built Docker image ${dockerImageName}"
    done
  fi

  if [[ "${RERUN}" != "true" && ("${NATIVE_BUILD}" == "false" || "${NATIVE_RUN}" == "true") ]]; then
    environmentVariables=$(jq -j '.environmentVariables // empty | join(";")' "$config")
    IFS=';' read -r -a variables <<<"$environmentVariables"
    for env in "${variables[@]}"; do
      cmd="export \"$env\""
      if [[ "${CI}" != "true" ]]; then
        echo "$cmd"
      fi
      eval "$cmd"
    done

    systemProperties=$(jq -r '
      if (.systemProperties // [] | length) == 0
        then "-DTEST_TYPE=PUPPETEER"
        else .systemProperties | map("-D" + .) | join(" ")
      end
    ' "${config}")

    bootstrapScript=$(jq -j '.bootstrapScript // empty' "${config}")
    bootstrapScript="${bootstrapScript//\$\{PWD\}/${PWD}}"
    bootstrapScript="${bootstrapScript//\$\{SCENARIO\}/${scenarioName}}"

    if [[ -n "${bootstrapScript}" ]]; then
      printgreen "Running bootstrap script: ${bootstrapScript}"
      chmod +x "${bootstrapScript}"
      eval "${bootstrapScript}"
      if [[ $? -ne 0 ]]; then
        printred "Bootstrap script [${bootstrapScript}] failed."
        exit 1
      fi

      if [[ "${NATIVE_RUN}" == "true" ]]; then
        printcyan "Waiting for bootstrap script to complete before CAS native image runs"
        if [[ "$CI" == "true" ]]; then
          sleep 25
        else
          sleep 10
        fi
      fi
    fi

    serverPort=8443
    processIds=()
    if [[ ! -z "$instances" ]]; then
      printcyan "Found instances: ${instances}"
    fi
    for ((c = 1; c <= instances; c++)); do
      dependencies="${casServerDependencies[$c]}"
      casArtifactToRun="${casServerArtifacts[$c]}"
      initScript=$(jq -j '.initScript // empty' "${config}")
      initScript="${initScript//\$\{PWD\}/${PWD}}"
      initScript="${initScript//\$\{SCENARIO\}/${scenarioName}}"
      scripts=$(echo "$initScript" | tr ',' '\n')

      for script in ${scripts}; do
        printgreen "Running initialization script: ${script}"
        chmod +x "${script}"
        eval "source ${script}"
        initScriptResult=$?
        set +e +u +o pipefail
        if [[ ${initScriptResult} -ne 0 ]]; then
          printred "Initialization script [${script}] failed."
          exit 1
        fi
      done

      if [[ "${NATIVE_RUN}" == "true" && -n "${initScript}" ]]; then
        printcyan "Waiting for initialization scripts to complete before CAS native image runs"
        if [[ "$CI" == "true" ]]; then
          sleep 25
        else
          sleep 10
        fi
      fi

      if [[ -n "${pendingBuildPid}" && "${pendingBuildInstance}" == "${c}" ]]; then
        awaitCasBuild
      fi

      if [[ "${INITONLY}" == "false" ]]; then
        runArgs=$(jq -j '.jvmArgs // empty' "${config}")
        runArgs="${runArgs//\$\{PWD\}/${PWD}}"
        runArgs="${runArgs} -Xms512m -Xmx4096m -Xss128m -server"
        runArgs="${runArgs} --add-modules java.se"
        runArgs="${runArgs} --add-exports java.base/jdk.internal.ref=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens java.base/java.lang=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens java.base/sun.nio.ch=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens java.base/java.util.regex=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens java.management/sun.management=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens jdk.management/com.sun.management.internal=ALL-UNNAMED"
        runArgs="${runArgs} --add-opens java.base/java.nio=org.apache.arrow.memory.core,ALL-UNNAMED"
        [ -n "${runArgs}" ] && echo -e "JVM runtime arguments: [${runArgs}]"

        properties=$(jq -j '.properties // empty | join(" ")' "${config}")

        filter=".instance$c.properties // empty | join(\" \")"
        echo "$filter" >$TMPDIR/filter.jq
        properties="$properties $(cat $config | jq -j -f $TMPDIR/filter.jq)"
        rm "$TMPDIR"/filter.jq
        properties="${properties//\$\{PWD\}/${PORTABLE_PWD}}"
        properties="${properties//\$\{SCENARIO\}/${scenarioName}}"
        properties="${properties//\%\{random\}/${random}}"
        properties="${properties//\$\{TMPDIR\}/${PORTABLE_TMPDIR}}"

        if [[ -n "${currentVariationProperties}" ]]; then
          properties="${properties} ${currentVariationProperties}"
          printcyan "Variation properties to include: ${currentVariationProperties}"
        fi

        if [[ "$DEBUG" == "true" ]]; then
          printgreen "Remote debugging is enabled on port $DEBUG_PORT"
          if [[ "$DEBUG_SUSPEND" == "y" ]]; then
            printyellow "Remote debugging will suspend JVM until debugger is attached to port $DEBUG_PORT"
          fi
          runArgs="${runArgs} -Xrunjdwp:transport=dt_socket,address=*:$DEBUG_PORT,server=y,suspend=$DEBUG_SUSPEND"
        fi
        runArgs="${runArgs} -XX:TieredStopAtLevel=1 "

        if [[ "${launchEnabled}" == "true" ]]; then
          printcyan "Launching CAS instance #${c} with properties [${properties}], system properties [${systemProperties}], run arguments [${runArgs}] and dependencies [${dependencies}]"
        fi

        springAppJson=$(jq -j '.SPRING_APPLICATION_JSON // empty' "${config}")
        [ -n "${springAppJson}" ] && export SPRING_APPLICATION_JSON=${springAppJson}

        # Instances started earlier in this loop are already running and watching these locations:
        # removing them again would delete their embedded service definitions and shared keystore.
        if [[ ${c} -eq 1 ]]; then
          printcyan "Cleaning leftover artifacts from previous runs..."
          rm -rf "$TMPDIR/keystore.jwks"
          rm -rf "$TMPDIR/cas"
        fi

        if [[ "${launchEnabled}" == "true" ]]; then
          rm -f "${PUPPETEER_DIR}/overlay/cas-instance-${c}.log"
          if [[ "${NATIVE_RUN}" == "true" && "${buildDockerImage}" != "true" ]]; then
            printcyan "Launching CAS instance #${c} under port ${serverPort} from ${casArtifactToRun}"
            nativeStartupLog="${PUPPETEER_DIR}/overlay/cas-instance-${c}.log"
            : > "${nativeStartupLog}"
            ${casArtifactToRun} \
              -Dcom.sun.net.ssl.checkRevocation=false \
              -Dlog.console.stacktraces=true \
              -DaotSpringActiveProfiles=none \
              -DVALIDATE_CONFIGURATION_ENABLED=false \
              $systemProperties \
              --spring.main.lazy-initialization=false \
              --spring.devtools.restart.enabled=false \
              --management.endpoints.web.discovery.enabled=true \
              --server.port=${serverPort} \
              --spring.profiles.active=none \
              --server.ssl.key-store="$keystore" ${properties} \
              --logging.level.org.apereo.cas.nativex.CasNativeWebApplication=info \
              --logging.level.org.apereo.cas.web.CasWebApplicationReady=info \
              > >(tee -a "${nativeStartupLog}") 2>&1 &
          elif [[ "${buildDockerImage}" == "true" ]]; then
            dockerImageName=$(dockerImageNameForInstance "$c")
            dockerHostDebugPort=$((5000 + c - 1))
            dockerHostJavaDebugPort=$((5005 + c - 1))
            dockerHostHttpPort=$((8080 + c - 1))
            printcyan "Launching docker container ${dockerImageName}:latest"
            docker run -d --rm \
              --name="${dockerImageName}" \
              -e SPRING_APPLICATION_JSON=${springAppJson} \
              -e SERVER_PORT=${serverPort} \
              -e RUN_ARGS="${runArgs}" \
              -e CAS_PROPERTIES="${properties}" \
              -p ${serverPort}:${serverPort} \
              -p ${dockerHostDebugPort}:5000 \
              -p ${dockerHostJavaDebugPort}:5005 \
              -p ${dockerHostHttpPort}:8080 \
              "${dockerImageName}":latest
            if [[ "${NATIVE_RUN}" == "true" ]]; then
              nativeStartupLog="${PUPPETEER_DIR}/overlay/cas-instance-${c}.log"
              : > "${nativeStartupLog}"
              docker logs -f "${dockerImageName}" > >(tee -a "${nativeStartupLog}") 2>&1 &
            else
              docker logs -f "${dockerImageName}" 2>/dev/null &
            fi
          else
            if [[ "${aotEnabled}" == "true" && "${serverType:-external}" != "external" ]]; then
              printgreen "The scenario ${scenarioName} will run with AOT"
              aotWorkingDirectory="${PWD}"
              aotArchiveToExtract="${casArtifactToRun}"
              if [[ ${instances} -gt 1 ]]; then
                aotWorkingDirectory="${PWD}/cas-instance-${c}-aot"
                rm -rf "${aotWorkingDirectory}" 2>/dev/null
                mkdir -p "${aotWorkingDirectory}"
                aotArchiveToExtract="${aotWorkingDirectory}/cas.${projectType}"
                cp "${casArtifactToRun}" "${aotArchiveToExtract}"
                if [ $? -ne 0 ]; then
                  printred "Unable to copy CAS artifact ${casArtifactToRun} for AOT extraction."
                  exit 1
                fi
              fi
              aotCasDirectory="${aotWorkingDirectory}/cas"
              rm -rf "${aotCasDirectory}" 2>/dev/null
              mkdir -p "${aotWorkingDirectory}"
              printcyan "Extracting CAS to ${aotCasDirectory}"
              aotArgs=${runArgs//suspend=y/suspend=n}
              aotArgs=${aotArgs//address=*:$DEBUG_PORT/address=*:15555}
              (cd "${aotWorkingDirectory}" && java ${aotArgs} -Djarmode=tools -jar "${aotArchiveToExtract}" extract >/dev/null 2>&1)
              if [ $? -ne 0 ]; then
                printred "Failed to extract CAS artifact ${aotArchiveToExtract} for AOT."
                exit 1
              fi
              aotLauncher="${aotCasDirectory}/cas.jar"
              if [[ ! -f "${aotLauncher}" ]]; then
                aotLauncher="${aotCasDirectory}/cas.${projectType}"
              fi
              if [[ ! -f "${aotLauncher}" ]]; then
                printred "CAS AOT extraction did not produce ${aotCasDirectory}/cas.jar or ${aotCasDirectory}/cas.${projectType}."
                ls -la "${aotCasDirectory}" 2>/dev/null
                exit 1
              fi
              printcyan "Launching CAS from ${aotLauncher} to perform a training run"
              java ${aotArgs} -XX:AOTCacheOutput=${aotCasDirectory}/cas.aot -Dspring.context.exit=onRefresh -jar "${aotLauncher}" >/dev/null 2>&1
              printcyan "Generated archive cache file ${aotCasDirectory}/cas.aot"
              runArgs="${runArgs} -XX:AOTCache=${aotCasDirectory}/cas.aot"
              casArtifactToRun="${aotLauncher}"
              rm -Rf ${PWD}/*.jfr
              sleep 2
            else
              printcyan "The scenario ${scenarioName} will run without AOT"
            fi

            if [[ "${serverType:-external}" == "external" ]]; then
              downloadAndRunExternalTomcat "$casArtifactToRun" \
                "${runArgs}" \
                -Dlog.console.stacktraces=true \
                $systemProperties \
                -Dcom.sun.net.ssl.checkRevocation=false \
                --spring.main.lazy-initialization=false \
                --spring.profiles.active=none \
                --spring.devtools.restart.enabled=false \
                --management.endpoints.web.discovery.enabled=true \
                --cas.audit.engine.enabled=true \
                --cas.audit.slf4j.use-single-line=true \
                ${properties}
            else
              rm -Rf ${PWD}/*.jfr
              printcyan "Launching CAS instance #${c} under port ${serverPort} from ${casArtifactToRun}"
              casStartupLog="${PUPPETEER_DIR}/overlay/cas-instance-${c}.log"
              : > "${casStartupLog}"
              java ${runArgs} \
                ${JFR_ARGS} \
                -Dlog.console.stacktraces=true \
                $systemProperties \
                -jar "${casArtifactToRun}" \
                --spring.main.lazy-initialization=false \
                -Dcom.sun.net.ssl.checkRevocation=false \
                --server.port=${serverPort} \
                --spring.profiles.active=none \
                --spring.devtools.restart.enabled=false \
                --management.endpoints.web.discovery.enabled=true \
                --server.ssl.key-store="$keystore" \
                --cas.audit.engine.enabled=true \
                --cas.audit.slf4j.use-single-line=true \
                --logging.level.org.apereo.cas.web.CasWebApplicationReady=info \
                ${properties} > >(tee -a "${casStartupLog}") 2>&1 &
            fi
          fi

          if [[ "${serverType:-external}" != "external" ]]; then
            pid=$!
            printcyan "Waiting for CAS instance #${c} under process id ${pid}"
          fi

          prefix="/cas"
          if [[ "$properties" =~ server\.servlet\.context-path=([^[:space:]]*) ]]; then
              value="${BASH_REMATCH[1]}"
              prefix="$value"
          fi
          printcyan "CAS server prefix is: $prefix"
          casLogin="https://localhost:${serverPort}${prefix}/login"
          healthCheckUrls=$(jq -r '.healthcheck?.urls[]?' "${config}" 2>/dev/null)
          url_array=()
          if [[ -n "$healthCheckUrls" ]]; then
            while IFS= read -r url; do
              url_array+=("$url")
            done <<<"$healthCheckUrls"
          else
            printcyan "No healthcheck urls found; using $casLogin instead..."
            url_array+=("${casLogin}")
          fi
          casInstancePid=""
          if [[ "${serverType:-external}" != "external" ]]; then
            casInstancePid="${pid}"
          fi
          waitForCasInstance "${c}" "${casInstancePid}" "${url_array[@]}"
          printcyan "CAS server ${casLogin} is up and running under process id ${pid}"

          if [[ "${serverType:-external}" != "external" ]]; then
            processIds+=($pid)
            serverPort=$((serverPort + 1))
            if [[ "$DEBUG" == "true" ]]; then
              DEBUG_PORT=$((DEBUG_PORT + 1))
            fi
          else
            echo "**********************************"
            cat "${CATALINA_HOME}/logs/catalina.out"
            echo "**********************************"
          fi
        else
          printyellow "Launch is disabled for scenario ${scenarioName}; skipping starting CAS instance."
        fi
        
      fi
    done

    printgreen "Ready!"
    if [[ "${INITONLY}" == "false" && ("${NATIVE_RUN}" != "true" || "${launchEnabled}" != "true") ]]; then
      readyScript=$(jq -j '.readyScript // empty' <"${config}")
      readyScript="${readyScript//\$\{PWD\}/${PWD}}"
      readyScript="${readyScript//\$\{SCENARIO\}/${scenarioName}}"
      scripts=$(echo "$readyScript" | tr ',' '\n')

      for script in ${scripts}; do
        printgreen "Running ready script: ${script}"
        chmod +x "${script}"
        if ! eval "${script}"; then
          printred "Ready script [${script}] failed."
          exit 4
        fi
      done
    fi
  fi

  awaitCasBuild

  RC=-1
  if [[ "${NATIVE_BUILD}" == "true" ]]; then
    RC=0
  fi

  if [[ "${DRYRUN}" != "true" && ("${NATIVE_BUILD}" == "false" || "${NATIVE_RUN}" == "true") ]]; then

    export NODE_TLS_REJECT_UNAUTHORIZED=0

    if [[ "${NATIVE_RUN}" == "false" ]]; then

      max_retries=1
      if [[ "$CI" == "true" ]]; then
        max_retries=3
      fi

      retry_count=0
      while [ $retry_count -lt $max_retries ]; do
        echo -e "**************************************************************************"
        echo -e "Attempt: #${retry_count}: Running ${scriptPath}\n"
        if (( PUPPETEER_SCRIPT_TIMEOUT > 0 )); then
          timeout --kill-after=10 "${PUPPETEER_SCRIPT_TIMEOUT}" node --unhandled-rejections=strict ${nodeArgs} ${scriptPath} ${config}
          RC=$?
          if [[ $RC -eq 124 || $RC -eq 137 ]]; then
            printred "Script: ${scriptPath} did not exit within ${PUPPETEER_SCRIPT_TIMEOUT} seconds"
          fi
        else
          node --unhandled-rejections=strict ${nodeArgs} ${scriptPath} ${config}
          RC=$?
        fi

        if [[ $RC -ne 0 ]]; then
          printred "Script: ${scriptPath} with config: ${config} failed with return code ${RC}"
          ((retry_count++))
          if [[ $retry_count -lt $max_retries ]]; then
            sleepfor 3
          fi
        else
          break
        fi
      done
      if [[ $RC -ne 0 ]]; then
        printred "Script: ${scriptPath} failed after ${retry_count} attempt(s); exiting with code 5"
        RC=5
      fi
    else
      printyellow "Running test scenario against a CAS native-image executable is disabled for scenario ${scriptPath}"
      RC=0
    fi
    echo -e "**************************************************************************\n"

    exitScript=$(jq -j '.exitScript // empty' "${config}")
    exitScript="${exitScript//\$\{PWD\}/${PWD}}"
    exitScript="${exitScript//\$\{SCENARIO\}/${scenarioName}}"

    [ -n "${exitScript}" ] &&
      printcyan "Exit script: ${exitScript}" &&
      chmod +x "${exitScript}" &&
      eval "${exitScript}"

    if [[ $RC -ne 0 ]]; then
      printred "Test scenario [${scenarioName}] has failed with exit code ${RC}."

      if [[ "${serverType:-external}" == "external" ]]; then
        echo "**********************************"
        cat "${CATALINA_HOME}/logs/catalina.out"
        echo "**********************************"
      fi
    else
      printgreen "Test scenario [${scenarioName}] has passed successfully."
    fi
  fi

  if [[ "${RERUN}" != "true" ]]; then
    if [[ "${INITONLY}" == "true" ]]; then
      printyellow "Test scenario is running in initialization-only mode."
      printyellow "This allows for the bootstrapping and initialization of the test scenario without actually running the test suite"
    fi

    if [[ "${CI}" != "true" && "${QUIT_QUIETLY}" == "false" ]]; then
      printgreen "Hit Enter to clean up scenario ${scenario}"
      read -r
    fi

    for p in "${processIds[@]}"; do
      printgreen "Killing CAS process ${p}..."

      if [[ -z ${JFR_ARGS} ]]; then
        kill -9 "$p" >/dev/null 2>&1 || true
      else
        kill "$p" >/dev/null 2>&1 || true
      fi
    done

    if [[ "${serverType:-external}" == "external" ]]; then
      printgreen "Stopping Apache Tomcat server..."
      "${CATALINA_HOME}/bin/shutdown.sh" >/dev/null 2>&1 || true
      rm -Rf "${CATALINA_HOME}" >/dev/null 2>&1 || true
    fi

    printgreen "Removing previous build artifacts..."
    rm -Rf "${PWD}"/cas >/dev/null 2>&1
    [ -n "${projectType}" ] && rm -f "$PWD"/cas.${projectType} >/dev/null 2>&1
    for ((c = 1; c <= ${instances:-1}; c++)); do
      [ -n "${projectType}" ] && rm -f "$PWD"/cas-instance-${c}.${projectType} >/dev/null 2>&1
      if [[ "${NATIVE_BUILD}" != "true" || "${NATIVE_RUN}" == "true" ]]; then
        rm -f "$PWD"/cas-instance-${c} >/dev/null 2>&1
      fi
      rm -Rf "$PWD"/cas-instance-${c}-aot >/dev/null 2>&1
    done
    rm -f "${public_cert}" >/dev/null 2>&1
    rm -Rf "${PUPPETEER_DIR}/overlay" >/dev/null 2>&1
    [ -d "${PUPPETEER_DIR}/screenshots" ] && rm -Rf "${PUPPETEER_DIR}/screenshots"/* >/dev/null 2>&1

    if [[ "${CI}" == "true" && $dockerInstalled -eq 0 ]]; then
      printgreen "Stopping Docker containers..."
      docker stop $(docker container ls -aq) >/dev/null 2>&1 || true
      docker rm $(docker container ls -aq) >/dev/null 2>&1 || true
    fi
    if [[ "${buildDockerImage}" == "true" ]]; then
      for ((c = 1; c <= ${instances:-1}; c++)); do
        dockerImageName=$(dockerImageNameForInstance "$c")
        printgreen "Stopping CAS Docker container ${dockerImageName}..."
        docker stop "${dockerImageName}" >/dev/null 2>&1
        docker rm "${dockerImageName}" >/dev/null 2>&1
      done
    fi
  fi
}

function weAreDone() {
  printgreen "Bye!\n"
  exit $RC
}

trap killPendingCasBuild EXIT

fetchCasVersion
parseArguments "$@"
export CAS_NATIVE_RUN="${NATIVE_RUN}"
validateScenario
prepareScenario

variationPropsArray=$(jq -c -r '.variations // [] | .[].properties // empty' "${config}")
if [[ -z "$variationPropsArray" ]]; then
  printcyan "No variations are defined for test scenario ${scenarioName} in ${config}"
  buildAndRun
else
  variationsArray=()
  while IFS= read -r line; do
    variationsArray+=("$line")
  done <<<"$variationPropsArray"

  for index in "${!variationsArray[@]}"; do
    element=${variationsArray[index]}
    variationName=$(jq -c -r '.variations['"${index}"'].name // empty' "${config}")
    export SCENARIO_VARIATION="${variationName}"
    
    currentVariationProperties=$(echo "${element}" | jq -j -r -c '. // empty | join(" ")')
    printcyan "Running test scenario ${scenarioName}, variation: ${index}"
    buildAndRun
    echo "================================================================"
  done
fi

weAreDone
