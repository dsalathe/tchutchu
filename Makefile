IMAGE_NAME:=ghcr.io/dsalathe/tchutchu
IMAGE_TAG:=latest

default:
	@cat ./Makefile
# Single local check, the same one PR CI runs: frontend build, Scala compile and tests.
verify: keystore build-info
	./mvnw -B -ntp verify
# Faster loops for backend-only work (the frontend is not rebuilt; the last built dist is reused).
MVN_BACKEND:=./mvnw -B -ntp -Dskip.npm -Dskip.installnodenpm
test-backend: keystore build-info
	$(MVN_BACKEND) test
jar-fast: keystore build-info
	$(MVN_BACKEND) package -DskipTests
# Runs the app on http://localhost:8081 with a computer opponent that answers at once.
run-local:
	TCHUTCHU_BOT_DELAY_MS=20 java -jar target/tchutchu.jar
# Bot-versus-bot balance report, e.g. make sim ARGS="--map classic --games 200 --routes --tickets" (see --help)
sim: keystore build-info
	@$(MVN_BACKEND) -q compile exec:java -Dexec.mainClass=ch.coachdave.tchutchu.sim.Simulate -Dexec.args="$(ARGS)"
# Rewrites the curated boards with the current balance rules (second track on chokepoints), offline.
upgrade-maps:
	@$(MVN_BACKEND) -q test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=ch.coachdave.tchutchu.mapgen.RegenerateCuratedMain -Dexec.args="$(ARGS)"
# Plays a full game against the computer in a headless browser, against a running server (make run-local).
e2e:
	node scripts/e2e-bot-game.cjs $(ARGS)
dist: keystore build-info
	./mvnw -Dmaven.artifact.threads=8 -T 1C clean verify
image:
	docker build -t $(IMAGE_NAME):$(IMAGE_TAG) .
push: image
	docker push $(IMAGE_NAME):$(IMAGE_TAG)
run:
	docker run -p 8080:8080 -p 8443:8443 $(IMAGE_NAME):$(IMAGE_TAG)
run-bash:
	docker run -i -t $(IMAGE_NAME):$(IMAGE_TAG) /bin/bash
build-info:
	@./generate-build-info.sh
keystore:
	@./generate-keystore.sh
chart:
	cd deployment/k8s/helm && make package
all: dist image chart
up: all run
