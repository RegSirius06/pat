# Verification · Проверка PAT

## Automated checks

From the repository root, use Java 21 and Gradle 9.2.1.

```sh
./test-core.sh
./gradle-local.sh clean build --console=plain
bash scripts/test-validation-gate.sh
python3 scripts/check-distribution.py
python3 scripts/test-shader.py
```

- `test-core.sh` compiles the game-independent classes on a plain JDK. It tests language syntax, generated assets, JAR discovery, caching, transformations, assembly, diagnostic errors and example programs.
- `clean build` compiles the NeoForge adapter and builds the runtime and CLI. `documentationTests` extracts the seven files in [RECIPES.md](RECIPES.md) and checks the resulting assets. The validator can correctly report zero resources in the library itself.
- The external Gradle test stages a local plugin, creates a temporary consuming project, checks deliberate errors and then builds the corrected project. Read the final PASS or failure status. Some invalid-file messages are intentional.
- `python3 scripts/check-distribution.py` checks the three archives for license files, component boundaries and expected entry points. It also checks local links in the Markdown guides.
- The shader test needs Python 3 and Linux EGL/OpenGL 4.3. On Mesa, `LIBGL_ALWAYS_SOFTWARE=1` exercises the software path. Record the reported renderer when comparing machines.

The [benchmark](PERFORMANCE.md) measures compiler throughput and pose sampling separately. It does not measure rendered frame rate or simulation time.

## In-game acceptance

A bare PAT installation should load without registering any content. Use a separate consuming mod with registered blocks and items to exercise the following features. Back up existing worlds before removing any mod that owns saved blocks.

| Check | Expected result |
|---|---|
| View a generated item and press F3+T | The icon returns with transparency and animation intact |
| Override one generated texture with a higher-priority PNG pack and reload | Only the intended texture changes. Removing the override restores the generated texture |
| Join two compatible casing materials and break a neighbor | Each retains its color. The newly exposed edge reappears |
| Mount a solid plate on the floor, wall and ceiling | Its shape touches the support on the same side as the model |
| Assemble, reverse halfway, save and reopen | The consumer restores the recorded cells and synchronizes its state |
| Join a dedicated server from a second client | Common code loads without client classes. Both players see the same material selection |

Search `logs/latest.log` under the game directory for `PAT:`. For a GPU test use [GPU.md](GPU.md). A cache hit needs no compute dispatch. A clean runtime without PAT sources can legitimately log zero resources.

## Быстрая проверка в игре

Проверяй отображение в моде, который использует PAT. Сама библиотека не регистрирует предметы. При наличии только PAT нулевое число ресурсов в журнале нормально.

1. Осмотри анимированный предмет, нажми F3+T и дождись повторной загрузки. Убедись, что прозрачный фон и движение сохранились.
2. Установи рядом корпуса разных материалов. Убери средний блок. На открытых гранях должна вернуться окантовка.
3. Проверь совпадение твёрдой части модели и коллизии на полу, стене и потолке. Декоративные части могут не иметь коллизии.
4. Перезайди в мир. Проверь материалы и состояние собранной машины. Сохранение и отправка состояния на клиент зависят от реализации мода машины.
5. Если после обновления исчезла текстура, проверь `logs/latest.log`, регистр путей, активные ресурс-паки и результат `validatePat`.
