# See https://tech.davis-hansson.com/p/make/
SHELL := bash
.DELETE_ON_ERROR:
.SHELLFLAGS := -eu -o pipefail -c
.DEFAULT_GOAL := all
MAKEFLAGS += --warn-undefined-variables
MAKEFLAGS += --no-builtin-rules
MAKEFLAGS += --no-print-directory
BIN := .tmp/bin
CACHE := .tmp/cache
LICENSE_HEADER_YEAR_RANGE := 2022-2026
LICENSE_HEADER_VERSION := v1.66.1
CONFORMANCE_VERSION := v1.0.8
PROTOC_VERSION ?= $(shell yq '.versions.protobuf' gradle/libs.versions.toml | cut -d'.' -f2-)
ifeq ($(PROTOC_VERSION),)
$(error "Unable to determine protoc version")
endif
GRADLE_ARGS ?=
PROTOC := $(BIN)/protoc
# Set CONNECT_CONFORMANCE to the path of an existing conformance runner to use
# it instead of the pinned release, which is then not downloaded.
CONNECT_CONFORMANCE ?= $(BIN)/connectconformance
CONNECT_CONFORMANCE_ARGS ?= -v --mode client --trace
CONFORMANCE_CLIENT ?= google-java
CONFORMANCE_SUITE ?= unary
CONFORMANCE_STYLE ?=
CONFORMANCE_CONFIG_PREFIX := $(if $(filter google-javalite,$(CONFORMANCE_CLIENT)),lite,standard)

UNAME_OS := $(shell uname -s)
UNAME_ARCH := $(shell uname -m)

.PHONY: all
all: build

$(BIN)/license-headers: Makefile
	mkdir -p $(@D)
	GOBIN=$(abspath $(BIN)) go install github.com/bufbuild/buf/private/pkg/licenseheader/cmd/license-header@$(LICENSE_HEADER_VERSION)

.PHONY: build
build: generate ## Build the entire project.
	./gradlew $(GRADLE_ARGS) build

.PHONY: buildplugin
buildplugin: ## Build the connect-kotlin protoc plugin.
	./gradlew $(GRADLE_ARGS) protoc-gen-connect-kotlin:installDist

.PHONY: clean
clean: ## Cleans the underlying build.
	./gradlew $(GRADLE_ARGS) clean

.PHONY: runconformance
runconformance: generate $(CONNECT_CONFORMANCE) ## Run all conformance suites.
	for client in google-java google-javalite; do \
		for style in suspend callback blocking; do \
			$(MAKE) -o generate runconformancecase CONFORMANCE_CLIENT=$$client CONFORMANCE_SUITE=unary CONFORMANCE_STYLE=$$style; \
		done; \
		$(MAKE) -o generate runconformancecase CONFORMANCE_CLIENT=$$client CONFORMANCE_SUITE=stream; \
	done

.PHONY: runconformancecase
runconformancecase: generate $(CONNECT_CONFORMANCE) ## Run a single conformance suite, selected by the CONFORMANCE_* variables.
	./gradlew $(GRADLE_ARGS) conformance:client:$(CONFORMANCE_CLIENT):installDist
	$(CONNECT_CONFORMANCE) $(CONNECT_CONFORMANCE_ARGS) \
		--conf conformance/client/$(CONFORMANCE_CONFIG_PREFIX)-$(CONFORMANCE_SUITE)-config.yaml \
		--known-failing @conformance/client/$(CONFORMANCE_CONFIG_PREFIX)-known-failing-$(CONFORMANCE_SUITE)-cases.txt -- \
		conformance/client/$(CONFORMANCE_CLIENT)/build/install/$(CONFORMANCE_CLIENT)/bin/$(CONFORMANCE_CLIENT) \
		$(if $(CONFORMANCE_STYLE),--style $(CONFORMANCE_STYLE))

ifeq ($(UNAME_OS),Darwin)
PROTOC_OS := osx
ifeq ($(UNAME_ARCH),arm64)
PROTOC_ARCH := aarch_64
else
PROTOC_ARCH := x86_64
endif
endif
ifeq ($(UNAME_OS),Linux)
PROTOC_OS = linux
PROTOC_ARCH := $(UNAME_ARCH)
endif

PROTOC_DOWNLOAD := $(CACHE)/protoc-$(PROTOC_VERSION).zip
$(PROTOC_DOWNLOAD):
	@if ! command -v curl >/dev/null 2>/dev/null; then echo "error: curl must be installed" >&2; exit 1; fi
	@if ! command -v unzip >/dev/null 2>/dev/null; then echo "error: unzip must be installed" >&2; exit 1; fi
	$(eval PROTOC_TMP := $(shell mktemp -d))
	curl -sSL https://github.com/protocolbuffers/protobuf/releases/download/v$(PROTOC_VERSION)/protoc-$(PROTOC_VERSION)-$(PROTOC_OS)-$(PROTOC_ARCH).zip -o $(PROTOC_TMP)/protoc.zip
	@mkdir -p $(dir $@)
	@mv $(PROTOC_TMP)/protoc.zip $@
	@rm -rf $(PROTOC_TMP)

$(PROTOC): $(PROTOC_DOWNLOAD)
	@mkdir -p $(BIN)
	unzip -DD -o -q $(PROTOC_DOWNLOAD) -d $(dir $(BIN)) bin/protoc
	chmod u+w $@

ifeq ($(origin CONNECT_CONFORMANCE),file)
CONNECT_CONFORMANCE_DOWNLOAD := $(CACHE)/connect-conformance-$(CONFORMANCE_VERSION).tgz
$(CONNECT_CONFORMANCE_DOWNLOAD):
	@if ! command -v curl >/dev/null 2>/dev/null; then echo "error: curl must be installed" >&2; exit 1; fi
	@if ! command -v tar >/dev/null 2>/dev/null; then echo "error: tar must be installed" >&2; exit 1; fi
	$(eval CONFORMANCE_TMP := $(shell mktemp -d))
	curl -sSL https://github.com/connectrpc/conformance/releases/download/$(CONFORMANCE_VERSION)/connectconformance-$(CONFORMANCE_VERSION)-$(UNAME_OS)-$(UNAME_ARCH).tar.gz -o $(CONFORMANCE_TMP)/conformance.tgz
	@mkdir -p $(dir $@)
	@mv $(CONFORMANCE_TMP)/conformance.tgz $@
	@rm -rf $(CONFORMANCE_TMP)

$(CONNECT_CONFORMANCE): $(CONNECT_CONFORMANCE_DOWNLOAD)
	@mkdir -p $(BIN)
	tar -x -z -f $(CONNECT_CONFORMANCE_DOWNLOAD) -O connectconformance > $@
	@chmod +x $@
endif

.PHONY: generate
generate: $(PROTOC) buildplugin generateconformance generateexamples ## Generate proto files for the entire project.
	rm -rf protoc-gen-connect-kotlin/build/generated/sources/bufgen || true
	buf generate --template protoc-gen-connect-kotlin/buf.gen.yaml -o protoc-gen-connect-kotlin
	rm -rf extensions/google-java/build/generated/sources/bufgen || true
	rm -rf extensions/google-javalite/build/generated/sources/bufgen || true
	buf generate --template extensions/buf.gen.yaml -o extensions
	make licenseheaders

.PHONY: generateconformance
generateconformance: $(PROTOC) buildplugin ## Generate protofiles for conformance tests.
	rm -rf conformance/client/google-java/build/generated/sources/bufgen || true
	rm -rf conformance/client/google-javalite/build/generated/sources/bufgen || true
	buf generate --template conformance/buf.gen.yaml -o conformance/client buf.build/connectrpc/conformance:$(CONFORMANCE_VERSION)

.PHONY: generateexamples
generateexamples: $(PROTOC) buildplugin ## Generate proto files for example apps.
	buf generate --template examples/buf.gen.yaml -o examples

.PHONY: help
help: ## Describe useful make targets.
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) | sort | awk 'BEGIN {FS = ":.*?## "}; {printf "%-30s %s\n", $$1, $$2}'

.PHONY: installandroid
installandroid: ## Install the example Android app.
	./gradlew $(GRADLE_ARGS) examples:android:installDebug

.PHONY: licenseheaders
licenseheaders: $(BIN)/license-headers ## Format all files, adding license headers.
	comm -23 \
		<(git ls-files --cached --modified --others --no-empty-directory --exclude-standard | sort -u ) \
		<(git ls-files --deleted | sort -u) | \
		xargs $(BIN)/license-header \
			--license-type "apache" \
			--copyright-holder "The Connect Authors" \
			--year-range "$(LICENSE_HEADER_YEAR_RANGE)"

.PHONY: lint
lint: ## Run lint.
	buf lint
	./gradlew $(GRADLE_ARGS) spotlessCheck

.PHONY: lintfix
lintfix: ## Applies the lint changes.
	./gradlew $(GRADLE_ARGS) spotlessApply

.PHONY: release
release: generate ## Upload artifacts to Maven Central.
	./gradlew $(GRADLE_ARGS) --info publishAndReleaseToMavenCentral --stacktrace --no-daemon --no-parallel --no-configuration-cache

.PHONY: releaselocal
releaselocal: ## Release artifacts to local maven repository.
	./gradlew $(GRADLE_ARGS) --info publishToMavenLocal

.PHONY: test
test: generate ## Run tests for the library.
	./gradlew $(GRADLE_ARGS) library:test
