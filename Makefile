# Local commands. Needs JDK 21+ ($JAVA_HOME, or `java` on the PATH), Node 22 and curl. No Docker: the container
# image is built on the EKS cluster (Kaniko Job), not from this Makefile.
#
#   make run          UI and API on http://localhost:8080 (one jar, as in the image)
#   make run-https    the same on https://localhost:8443 with a self-signed certificate (the browser will warn)
#   make smoke        check a running server; BASE_URL=... and, for the self-signed certificate, SMOKE_FLAGS=--insecure
#   make test         backend verify (tests and coverage gate), then the frontend tests
#   make backend      API only, with Maven
#   make frontend     UI dev server on http://localhost:3000, calling the API on :8080

# The executable jar: artifact and version come from backend/pom.xml.
JAR := backend/target/analyse-sg-hdb-0.0.1-SNAPSHOT.jar
# The same JDK as ./mvnw uses: $JAVA_HOME when set, otherwise the first `java` on the PATH.
JAVA := $(if $(JAVA_HOME),$(JAVA_HOME)/bin/java,java)
TLS_DIR := var/tls
BASE_URL ?= http://localhost:8080
SMOKE_FLAGS ?=
# Install the frontend dependencies only when they are missing (npm ci deletes node_modules first).
NPM_CI := { [ -d node_modules ] || npm ci; }

.PHONY: test backend frontend web-export package run run-https smoke

test:
	cd backend && ./mvnw -B verify
	cd frontend && $(NPM_CI) && npm test

backend:
	cd backend && ./mvnw spring-boot:run

frontend:
	cd frontend && $(NPM_CI) && NEXT_PUBLIC_API_URL=http://localhost:8080 npm run dev

# Build the static UI and copy it where Spring Boot serves it from (backend/src/main/resources/static is git-ignored).
web-export:
	cd frontend && $(NPM_CI) && NEXT_OUTPUT=export NEXT_PUBLIC_API_URL= npm run build
	rm -rf backend/src/main/resources/static
	mkdir -p backend/src/main/resources/static
	cp -R frontend/out/. backend/src/main/resources/static/

# The executable jar with the UI inside.
package: web-export
	cd backend && ./mvnw -B -DskipTests package

run: package
	$(JAVA) -jar $(JAR)

# Same as run, on port 8443 over HTTPS. The certificate and key are created in var/tls (git-ignored) when missing or
# expired; the certificate is self-signed and lasts 30 days.
run-https: package
	@openssl x509 -checkend 0 -noout -in $(TLS_DIR)/cert.pem >/dev/null 2>&1 && [ -f $(TLS_DIR)/key.pem ] || { \
	  echo "Creating a self-signed certificate for localhost in $(TLS_DIR) (valid for 30 days)"; \
	  umask 077 && mkdir -p $(TLS_DIR) && \
	  openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj "/CN=localhost" \
	    -keyout $(TLS_DIR)/key.pem -out $(TLS_DIR)/cert.pem; }
	$(JAVA) -jar $(JAR) --server.port=8443 --server.ssl.bundle=local \
	  --spring.ssl.bundle.pem.local.keystore.certificate=file:$(TLS_DIR)/cert.pem \
	  --spring.ssl.bundle.pem.local.keystore.private-key=file:$(TLS_DIR)/key.pem

# Needs a running server, for example `make run` in another terminal.
smoke:
	scripts/smoke.sh $(SMOKE_FLAGS) $(BASE_URL)
