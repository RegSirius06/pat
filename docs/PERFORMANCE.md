# PAT 1.0.0 · Нагрузочный тест / Benchmark

```sh
./gradle-local.sh build
java -Xmx512m -cp build/libs/pat-core-1.0.0.jar scripts/PatBenchmark.java
```

Стенд использовал OpenJDK 21.0.13.1 на Linux. JVM видела 9 логических процессоров. Ограничение кучи 512 МиБ не означает, что столько памяти было занято. Приведён один запуск релизного компилятора. Результат зависит от файловой системы, JIT, фоновой нагрузки и сборщика мусора.

| Измерение / Workload | Результат / Result |
|---|---:|
| 10 000 разных 16×16, пустой кэш PAT / cold | 1415.68 ms |
| Повторное чтение с 10 000 попаданий в кэш RAM / warm | 211.23 ms |
| Сумма длин PNG / encoded payload | 1 455 821 B |
| 1 000 сборок и 300 роторов / p50 | 0.113 ms |
| Тот же расчёт / p95 | 0.447 ms |
| Максимум / max | 7.276 ms |

Тест создаёт файлы до начала замера. В каждой текстуре уникальный цвет фона и белая диагональ. Время включает поиск файлов, чтение, хеширование, вызов компилятора и кодирование PNG при промахе. Повторный запуск использует тот же объект кэша 32 МиБ. Считаются отдельно фазы компиляции ресурсов и вычисления поз. В каждой из 1 000 проб после 300 прогревочных вызовов читаются 1 000 собранных двухблочных состояний и вычисляются 300 одночастных роторов. Контрольная сумма 7049205.6543. Тест проверяет число файлов, промахов, попаданий и конечность результата.

Это измерение работы Java на CPU. В него не входят отрисовка, сборка атласа, освещение, чанки, пакеты, симуляция машин и электрические сети. По нему нельзя предсказать FPS или TPS фабрики. Следующий полезный замер стоит провести с реальной машиной в мире, сравнив одну сцену в покое и в работе при одинаковой камере и дальности прорисовки.

**English.** One Linux run on OpenJDK 21.0.13.1 with nine visible processors and a 512 MiB heap ceiling. The script creates 10,000 distinct files before timing. Each uses a solid color and a diagonal. The timed CPU path includes discovery, file reads, hashing and PNG generation on cache misses. The second pass uses the same 32 MiB RAM cache. Cold means empty PAT cache, with no attempt to flush the OS page cache. Encoded payload excludes cache overhead, heap and VRAM. A separate loop samples 1,000 already formed two-cell machines and computes 300 independent single-part rotor poses per iteration, with 300 warm-ups and 1,000 samples. The script checks cache counters and consumes results through a checksum. The test excludes Minecraft rendering, atlas stitching, network traffic, chunk updates and machine simulation. It measures neither FPS nor server TPS.
