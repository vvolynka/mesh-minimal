.PHONY: help server server-build client debug release install bundle clean

help:
	@echo "make server        — запустить сервер логов"
	@echo "make server-build  — собрать автономный dist/server/"
	@echo "make client        — собрать debug APK в dist/"
	@echo "make release       — собрать release APK в dist/"
	@echo "make bundle        — сервер + debug APK"
	@echo "make install       — установить debug APK на устройство"

server:
	./tools/run_server.sh

server-build:
	./tools/build_server.sh

client: debug

debug:
	./tools/build_client.sh debug

release:
	./tools/build_client.sh release

install: debug
	adb install -r dist/app-debug.apk

bundle: server-build debug

clean:
	./gradlew clean
	rm -rf dist
