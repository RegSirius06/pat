# PAT 1.2.0 · Picture as Text

[English](README.md) · Minecraft Java 1.21.1 · NeoForge 21.1.268 · Java 21

PAT превращает текстовые описания в текстуры и модели для обычного загрузчика ресурсов Minecraft. У машин могут быть разные материалы, подвижные детали, анимация сборки и статическая коллизия. Мод машины определяет её поведение, правила сборки, физику и синхронизацию с сервером.

[Скачать 1.2.0](https://github.com/RegSirius06/pat/releases/tag/v1.2.0) · [Что изменилось](CHANGELOG.md)

## Интерфейсы в 1.2

[Руководство по PAT GUI, HUD и профессиям](docs/GUI-1.2-RU.md) · [Пример раскладки](src/main/resources/assets/patgui/gui/alloy.patgui)

GUI встроен в PAT. Удали отдельный прототип. В главном меню нажми F8. Для демонстрационного инженера, стенда и торговли есть дополнительный мод [PAT Guild](pat-guild).

## Новые сцены и просмотрщик

[Сцены и подключение 1.1.0](docs/FEATURES-1.1-RU.md) · [Механизмы PATRIG 2](docs/VISUALS-1.1-RU.md)

[Руководство по PATE и PAT Studio](docs/SCENES-RU.md) · [Примеры](examples/assets/workshop/visuals)

В версии 1.1.0 появились процедурная геометрия, слои анимации, отдельные клиентские рендереры, предпросмотр и экспорт в PNG, GLB и glTF. Старые форматы и Java API сохранены. В MineEnergy 0.11.0 зависимость от PAT закреплена на точной версии. Для проверки с ним прочти раздел о совместимости перед заменой JAR.

## Установка

| Файл | Куда положить |
|---|---|
| `pat-neoforge-1.2.0.jar` | В `mods/`. При использовании общего Java API он нужен и клиенту, и серверу |
| `pat-core-1.2.0.jar` | В каталог инструментов для запуска через `java -jar` |
| `pat-repository/` | В корень проекта для подключения плагина Gradle |

При запуске одной библиотеки список игровых предметов и блоков останется прежним. Для проверки без запуска игры выполни `./gradle-local.sh documentationTests` в проекте PAT. Эта задача извлечёт [семь примеров](docs/RECIPES.md) из документации, проверит их синтаксис и скомпилирует 171 ресурс во временном каталоге.

## Подключить к своему моду

Положи JAR библиотеки в `libs/` проекта. В существующий блок `dependencies` файла `build.gradle` добавь строку

```groovy
implementation files('libs/pat-neoforge-1.2.0.jar')
```

В `src/main/resources/META-INF/neoforge.mods.toml` укажи зависимость. В примерах идентификатор твоего мода — `factory`. Замени его своим во всех путях и ссылках.

```toml
[[dependencies.factory]]
modId="pat"
type="required"
versionRange="[1.2.0]"
ordering="AFTER"
side="BOTH"
```

Если мод использует исключительно клиентские ресурсы и общий код нигде не обращается к классам PAT, можно выбрать `CLIENT`. Не импортируй клиентский рендерер в классы, которые загружает выделенный сервер.

Библиотека в `mods/` работает при загрузке игры. Чтобы ошибка в исходнике останавливала сборку, подключи также плагин. В `settings.gradle` добавь `maven { url = uri('pat-repository') }` внутрь `pluginManagement.repositories`, сохранив остальные репозитории. В `build.gradle` в существующем блоке `plugins` добавь

```groovy
id 'pat.resources' version '1.2.0'
```

Для разработки из двух соседних каталогов можно подключить плагин через `includeBuild('../pat/pat-gradle-plugin')` в `pluginManagement` и опустить номер версии в `plugins`. Выбери один способ. Проверки, экспорт и диагностика описаны в [VALIDATION.md](docs/VALIDATION.md).

## Первая текстура

Создай `src/main/resources/assets/factory/textures/item/meter.pat`.

```text
pat 2
size 16 16
background none
rect 2 2 13 13 #1C2832
outline 2 2 13 13 #87A0AE
line 7 9 10 5 #FFA145
pixel 7 9 #FFE1B7
```

Точка `0 0` находится слева сверху. X растёт вправо, Y вниз. Обе границы входят в диапазон. Цвет записывается как `#RRGGBB` или `#RRGGBBAA`, где AA задаёт прозрачность. `none` даёт полностью прозрачный пиксель. Для предмета создай `assets/factory/models/item/meter.json` в тех же ресурсах.

```json
{"parent":"minecraft:item/generated","textures":{"layer0":"factory:item/meter"}}
```

Зарегистрируй предмет `factory:meter` в своём моде. При загрузке PAT создаст виртуальный PNG. Обычный ресурс более высокого приоритета может его заменить. Не клади экспортированные копии поверх исходных ресурсов, если хочешь видеть изменения после пересборки. Внешние ресурс-паки могут поставлять обычные PNG и JSON. Исходники PAT считываются из модов.

| Задача | Формат и пример |
|---|---|
| Точки, матрицы, палитры | PAT 1, [синтаксис](docs/LANGUAGE.md) |
| Формулы, условия, циклы, шаблоны, кадры | PAT 2, [индикатор](docs/RECIPES.md) |
| Наследование, открытые и закрытые слои, материалы | PAT 3, [объекты](docs/OBJECTS.md) |
| Совмещение нескольких изображений | PAT 4, [композиция](docs/RECIPES.md) |
| Кубоиды, UV, свечение, наследование геометрии | PATM 1 и 2, [модели](docs/MODELS.md) |
| Стыки граней соседних кубов | PATC 1 и 2, [материалы](docs/MIXED-MATERIALS.md) |
| Движение нескольких деталей | PATRIG 1 и 2, [описание анимации](docs/RIGS.md) и [Java API](docs/VISUAL-API.md) |

## Семейство материалов

Один файл `assets/factory/textures/block/metals.patv` создаёт три текстуры.

```text
variants 1
variant steel 84929C
variant copper B97B51
variant iron 8B969E
source
pat 1
size 16 16
background #@material@
line 0 0 15 0 #DDDDDD
```

`@id@` принимает имя результата, `@material@` — второй аргумент каждой строки. В примере получатся `factory:block/steel`, `factory:block/copper` и `factory:block/iron`. В `models/` используй после `source` программу PATM, в `blockstates/` — PATC. Имена из [примера корпусов](docs/RECIPES.md) выбирают палитры фона и кромок. Для разного оформления при одной геометрии переопредели `texture` у потомка PATM 2.

Семейство содержит от 1 до 64 строк. Имя результата допускает строчные латинские буквы, цифры, подчёркивание и дефис после первого символа. Материал допускает латинские буквы, цифры и подчёркивание. Оба поля ограничены 64 символами. Подстановка однократная. Пути `include` и `image` указывай явно. Повтор имени, выход из каталога, ошибка в любом варианте и конфликт с другим сгенерированным ресурсом останавливают валидацию.

## Как сохранить смешанную машину

Если все исходные блоки остаются в мире, Minecraft уже хранит их состояния. Если контроллер заменяет конструкцию, до замены сохрани блоки по относительным координатам. Проверь состав и загрузку чанков в коде машины.

```java
var cells = PatBlockSnapshot.capture(level, controllerPos, absolutePositions);
tag.put("PatCells", cells.save());
```

При чтении NBT восстанови состояния. Передай их на клиент при начале отслеживания машины и после изменений. На клиенте создай один проигрыватель на экземпляр машины.

```java
var cells = PatBlockSnapshot.load(tag.getList("PatCells", Tag.TAG_COMPOUND));
var plan = cells.plan(java.util.function.Function.identity());
var player = PatApi.assembly(plan, 12, alreadyFormed);
```

В рендерере с началом координат у контроллера вызывай

```java
player.setAssembled(formed, gameTime);
PatAssemblyRenderer.renderBlocks(player.frame(gameTime + partialTick),
        poseStack, buffers, packedLight, overlay);
```

Классы `PatBlockSnapshot` и `PatAssemblyRenderer` находятся в `pat.neoforge`. Загружай рендерер только на физическом клиенте. `PatApi` находится в `pat`.

`PatBlockSnapshot` хранит от 1 до 4096 уникальных позиций, идентификаторы блоков и свойства `BlockState`, включая направления соединений. Инвентарь, энергию и другие данные `BlockEntity` сохраняет сам мод. Восстановление исходных блоков в мире также выполняет он. Для обычных моделей подходит `renderBlocks` с общим светом. Специальные рендереры, собственные данные модели и освещение по ячейкам требуют отдельной обработки. Если исходные блоки уже видны, повторная отрисовка создаст мерцание.

Для неподвижного корпуса можно анимировать замок по `frame.progress()`. Для полной смены геометрии передай исходные модели, модели замены и точку перехода в `PatAssembly.Plan`. Выбор материалов делай при изменении машины. Хранить отдельную текстуру для каждой перестановки сотни блоков не требуется.

## Коллизия и ориентация

Включи `collision true` внутри нужных элементов `.patm`. По умолчанию элементы декоративные. Пример для `assets/factory/models/block/motor.patm` использует сталь из семейства выше.

```text
patm 1
texture shell factory:block/steel
texture particle #shell
element 1 0 2 15 3 14
    faces #shell
    collision true
end
```

В классе блока после обнаружения модов один раз создай форму. Используй `pat.neoforge.PatShapes`.

```java
private static final VoxelShape SHAPE = PatShapes.load("factory", "block/motor");

@Override
protected VoxelShape getShape(BlockState state, BlockGetter level,
                              BlockPos pos, CollisionContext context) {
    return SHAPE;
}
```

Обе стороны читают встроенный `.patm` мода. Смена клиентского ресурс-пака не меняет столкновения на сервере. Сохрани этот файл в JAR даже при экспорте ресурсов. Для семейства моделей используй отдельный конкретный `.patm` с общей наследуемой геометрией. Учитываются элементы экспортируемой модели PATM 2 после наследования, замены и удаления. Внешние JSON-родители не разбираются.

Твёрдые элементы должны иметь положительный объём внутри `0..16` по всем осям и не иметь команды `rotation`. Если ни один элемент не отмечен, форма пустая. При особых правилах блока отдельно переопредели `getCollisionShape`. Для монтажа на стены и потолок используй `PatCollision.load(path).mounted(new PatTransform.Mount(support, roll))` и `PatShapes.of(...)`. Кэшируй формы для шести направлений опоры и четырёх поворотов. Геометрия подвижных деталей не меняет статическую форму во время игры.

## Подвижные модели

Задай корневое преобразование модели, затем анимируй дочерние детали относительно него. Для летательного аппарата положение и ориентацию задаёт рендерер сущности, а PATRIG может двигать шасси и створки. Полёт, ввод игрока, столкновения и пересылку состояния определяет мод транспорта.

```java
var rig = PatApi.spin(new PatAssets.Key("factory", "block/rotor"),
        new PatTransform.Vec3(0, 1, 0), new PatTransform.Vec3(8, 8, 8), 40);
var rotor = PatApi.animation(rig);
rotor.speed(0.5, now);
var pose = rotor.pose(root, now + partialTick);
```

Создай `rig` один раз, `rotor` — для каждой машины. Обновляй скорость при изменении состояния, а позу вычисляй для видимых частей. Для выдвижения есть `PatApi.slide`, для переходов между режимами — `PatApi.states`. Порядок регистрации моделей и работа со временем разобраны в [VISUAL-API.md](docs/VISUAL-API.md). Если риг читается однократно при запуске, после изменения файла перезапусти клиент.

## Сборка и отладка

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
./gradle-local.sh clean build --console=plain
./gradle-local.sh :pat-gradle-plugin:publish
./gradle-local.sh runClient
```

Первый запуск загружает Gradle и зависимости. Задача `:pat-gradle-plugin:publish` записывает локальный Maven-репозиторий в `pat-gradle-plugin/build/repository/`. Для подключения в другом проекте скопируй этот каталог под именем `pat-repository`. Отдельный компилятор работает с Java 21 без Minecraft. Ниже предполагается, что файлы примера уже лежат в ресурсах твоего мода, а входные файлы одиночных команд доступны в текущем каталоге.

```bash
java -jar build/libs/pat-core-1.2.0.jar validate src/main/resources
java -jar build/libs/pat-core-1.2.0.jar batch src/main/resources build/preview
java -jar build/libs/pat-core-1.2.0.jar compile meter.pat meter.png
java -jar build/libs/pat-core-1.2.0.jar model motor.patm motor.json
java -jar build/libs/pat-core-1.2.0.jar import meter.png restored.pat
java -jar build/libs/pat-core-1.2.0.jar optimize restored.pat compact.pat
```

`batch` пишет в указанный каталог и не удаляет старые файлы. Экспорт Gradle очищает свой каталог. В сообщении об ошибке смотри ID варианта, путь и строку. Неизвестный материал проверяй в `.patlib`, а при пропавшей текстуре сверь регистр идентификатора и наличие модели. В игровом журнале ищи `PAT:`. Для проверки OpenGL 4.3 подключи мод с исходниками PAT и запусти `./gradle-local.sh runClient -PpatBackend=gpu -PpatCache=false -PpatVerifyGpu=true`. Значение `GL compute frames` выше нуля подтверждает выполнение шейдера. При отсутствии контекста работает CPU. Отдельной реализации вычислений на Vulkan нет.

[Методика измерений](docs/PERFORMANCE.md) · [Проверки](docs/TESTING.md) · [Границы API](docs/MACHINES.md)

[MIT](LICENSE) · © 2026 PAT contributors. Проект не связан с Mojang или Microsoft.
