# PAT 1.2.0 · Сцены, механизмы и PAT Studio

Требуется Java 21. Для игры нужны Minecraft Java 1.21.1 и NeoForge 21.1.268. В ядре и в Gradle-плагине нет классов Minecraft. Исходные форматы PAT, PATM, PATRIG, PATC, PATV и PATLIB продолжают работать. Сцены хранятся отдельно в `assets/<namespace>/visuals`. Их проверяют `validatePat` и CLI. В JAR потребителя они должны оставаться исходниками, как PATRIG. Команда `batch` экспортирует статические ресурсы.

## Попробовать за минуту

В готовом архиве открой терминал в каталоге с `examples` и `tools`. При сборке из исходников замени путь к JAR на `build/libs/pat-core-1.2.0.jar`.

```bash
PAT=tools/pat-core-1.2.0.jar
W=examples/assets/workshop
java -jar "$PAT" validate examples
java -jar "$PAT" preview "$W/visuals/drive.pate"
java -jar "$PAT" preview "$W/visuals/walker.pate"
java -jar "$PAT" preview "$W/models/block/base.patm"
java -jar "$PAT" preview "$W/rigs/lift.patrig"
java -jar "$PAT" preview "$W/visuals/link.pate" --set connections=12
java -jar "$PAT" render "$W/visuals/flower.pate" --tick 5 --set seed=42 --output flower.png
java -jar "$PAT" export "$W/visuals/walker.pate" --format glb --duration 40 --output walker.glb
java -jar "$PAT" export "$W/visuals/drive.pate" --format gltf --duration 40 --output drive.gltf
```

Перетаскивание мышью вращает камеру. Колесо меняет масштаб. Fit заново подбирает кадр. В панели справа можно остановить время, включить перспективу, сетку, оси, точки вращения, коллизии, скрыть детали и подобрать оттенок текстуры. При сохранении основного файла или уже открытой зависимости Studio проверяет время изменения и перезагружает сцену. Если новая версия не разбирается, остаётся последняя удачная.

У `render` есть параметры `--yaw`, `--pitch` в градусах, `--tick` и повторяемый `--set имя=число`. PNG и экспорт работают без графического окружения. Для PATM нужен исходник с локальными элементами. Сохрани структуру `assets`, чтобы разрешались ссылки на текстуры и подмодели. Превью показывает отсутствующие текстуры шахматным узором. Родительские vanilla JSON, чужие загрузчики и атлас игры вне Minecraft недоступны.

Экспорт сохраняет иерархию жёстких узлов и локальные TRS-преобразования, прикреплённую геометрию, UV, цвет, свечение и PNG. При `--duration N` создаётся один смешанный клип с шагом в тик, до 2400 тиков и 250000 отсчётов по всем узлам. Без параметра сохраняется поза. Время в glTF идёт в секундах, блок равен единице. Видимость, материалы и состав геометрии берутся при старте. Очень быстрые вращения свыше 180° за тик могут воспроизводиться в другую сторону. Экспорт жёстких костей не создаёт skin с весами вершин. Studio показывает упрощённое представление панелей, частиц и позы. Игровые предметы и точные позы доступны в клиенте. Бак в Studio показывается геометрией цвета из файла.

## Совместимость с MineEnergy 0.11.0

В оригинале стоит точный диапазон `[1.0.0]`. Для новой сборки потребителя укажи в его `neoforge.mods.toml` значение `versionRange="[1.2.0]"` у зависимости `pat` и замени JAR в `libs`. Для проверки готового оригинального JAR можно создать отдельную копию.

```bash
python3 scripts/mineenergy-0.11-compat.py /path/to/mineenergy-0.11.0.jar
```

Скрипт проверяет версию, не перезаписывает существующий файл, отклоняет подписанные архивы и сверяет все записи. В `mods` оставь одну копию каждого мода. У клиента и сервера должны совпадать версии. Код MineEnergy, игровая логика и старые рендереры остаются прежними. Для применения сцен потребуется регистрация в исходниках потребителя.

## Клиентская регистрация

Создай один экземпляр `pat.neoforge.PatVisuals` в конструкторе клиентской точки входа своего мода до событий регистрации рендереров. Передай ему шину мода. Класс со ссылками на клиентские типы должен загружаться только на физическом клиенте. Для модов с единым конструктором вынеси этот код в отдельный класс с `@Mod(value="workshop", dist=Dist.CLIENT)`. Замени ID и поставщики типов на свои.

```java
PatVisuals visuals = new PatVisuals(modBus);
visuals.blockEntity(CRUSHER_ENTITY, "workshop:drive", (machine, visual) -> {
    visual.set("active", machine.isActive());
    visual.set("rpm", machine.getRPM());
    visual.set("temperature", machine.getTemperature());
    visual.item("displayed_item", machine.getInput());
});
visuals.entity(IRID, "workshop:walker", (mob, visual) ->
    visual.set("working", mob.isWorking()));
visuals.armor(JETPACK, "workshop:jetpack", (player, stack, visual) ->
    visual.set("charge", getCharge(stack)));
visuals.connected(CABLE_ENTITY, "workshop:link", (state, visual) ->
    visual.connections(getConnectionMask(state)));
visuals.blockEntity(TANK_ENTITY, "workshop:tank", (tank, visual) ->
    visual.fluid("fluid", tank.getFluid()).set("stored", tank.getFluid().getAmount())
          .set("maximum", tank.getCapacity()));
```

Регистрация заменяет BER или EntityRenderer указанного типа. Не регистрируй два рендерера на один тип. Для `connected` нужен поставщик BlockEntityType. У обычных блоков без BE остаётся PATC или собственный адаптер. Четвёртый аргумент `blockEntity` принимает локальный AABB в блоках для крупных и подвижных механизмов, по умолчанию единичный куб. Для внешних моделей применяется стандартное запекание через RegisterAdditional. При перезагрузке ресурсы считываются заново, история анимации сбрасывается. Разбор файлов во время каждого кадра отсутствует.

Вне игры достаточно `PatScene.parse(text)`, затем одного `scene.player()` на экземпляр. Вызывай `player.sample(visual, fractionalTick)`. Результат содержит карты матриц и команды отрисовки. `frame.meshBounds()` вычисляет границы видимой сетки текущего кадра, исключая внешние предметы и запечённые модели. У одного игрока анимации должен быть один поток. Не передавай один Player всем одинаковым машинам.

## Язык сцены

Описание начинается с `pate 1`. Комментарии начинаются с `//`. Каждый блок завершается `end`. Файл до 2 МиБ, до 4096 узлов, 131072 граней и 16384 каналов слоёв. Числа могут быть дробными и отрицательными. Единица длины равна 1/16 блока. Высота 300 допустима.

- `input rpm 60` задаёт значение по умолчанию и ползунок. Необъявленный параметр читается как 0. `let angle integral(rpm * 6)` вычисляется по порядку один раз за кадр. Две детали могут читать `angle` и `-angle`.
- `part name [parent]` использует общие координаты детали. `pivot x y z` задаёт центр вращения в её координатах. У `bone name [parent]` pivot задаёт положение локального начала относительно родителя. `root` обозначает отсутствие родителя. `position` и `offset` дают дополнительное смещение.
- `rotate y выражение`, `translate x выражение`, `scale z выражение`, `visible выражение`. Для произвольной оси укажи `axis 1 1 0` и `rotate axis angle`. Масштаб ≤ 0 скрывает поддерево. Сначала применяются масштаб и вращения X, Y, Z, затем произвольная ось и перенос. Углы в градусах. `model workshop:block/base` подключает внешнюю модель.
- `template Base` сохраняет накопленные узлы под именем Base и очищает текущий набор. Далее `extends Base`, `remove head` и новое объявление head заменяют узел. Наследование действует внутри файла. Все текстуры и материалы объявляй до использования.
- `collision 0 0 0 16 13 16` добавляет статическую коробку в пределах блока. Для формы передай `new PatCollision(scene.collision())` общему коду владельца блока. Изменяемый клиентский ресурс не должен определять серверную физику.
- `texture skin workshop:entity/skin` объявляет ссылку, в примитиве используй `texture skin`. Для сплошного цвета используй `color #RRGGBB` или `#RRGGBBAA`. В Java `visual.color` принимает ARGB. `material NAME` поддерживает `texture`, `tint`, `alpha`, `emission` от 0 до 15, `uv_u`, `uv_v`, `uv_rotate`, `visible`. В примитиве `material NAME` копирует настройки, затем их можно уточнить. Для переключения текстур используй texture_if. Свечение меняет свет вершин, освещение мира остаётся у блока. Для запечённых PATM действуют RGB и свет, динамические UV рассчитаны на PATE.

### Время, слои и параметры

`time` идёт в секундах, `tick` в тиках. 20 тиков равны секунде. `integral` накапливает значение методом трапеций между моментами выборки. Первая выборка даёт 0. Повторный кадр в тот же момент ничего не добавляет. Обратный ход часов сбрасывает историю. При нулевой скорости фаза стоит. `smooth(value,seconds)` даёт экспоненциальное сглаживание. Для механизма используй `integral(smooth(rpm,0.2)*6)`. При длительном отсутствии отрисовки известны только граничные скорости. Для точной привязки к серверу передавай готовую фазу из мода.

Поддерживаются арифметика, сравнения, `!`, `&&`, `||`, `sin`, `cos` в радианах, `abs`, `min`, `max`, `clamp(x,lo,hi)`, `lerp(a,b,t)`, `smoothstep(lo,hi,x)`, `floor`, `ceil`, `mod`, `sqrt`, `pow`, `noise(x[,seed])`, `random(lo,hi)` с привязкой к seed, `mix(color1,color2,t)`, `smooth` и `integral`. Деление на ноль даёт 0. Векторы читаются через `.x`, `.y`, `.z`. Для перечисления `visual.set("mode", Mode.ACTIVE)` доступны `mode.active` и порядковый номер `mode`.

У сущностей есть age, velocity, head_pitch, body_yaw, partial_tick, on_ground, swimming, sneaking, seed. У LivingEntity также walk_phase, walk_speed, head_yaw, attack_progress, hurt_progress, death_progress, flying, sleeping, using, main_hand и off_hand. Собственный callback может переопределить значения. У BER и сущностей доступен distance в блоках. Используй `visible distance < 32` для мелких деталей, а у упрощённой версии обратное условие. Пример ветра, роста, сезона и вариаций находится в flower.pate.

В walker.pate есть отдельный клип и три слоя. В `animation` задаются duration в тиках, loop и каналы bone. Каждый блок bone описывает один канал и ключи `key время значение step|linear|smooth` с нулевого времени. `layer` может ссылаться на клип или содержать прямые каналы. `clock` выбирает выражение времени, `weight` ограничен 0…1, `mask` перечисляет точные имена костей, `fade` задаёт постоянную времени в секундах. Слои идут по возрастанию priority. Override смешивает с предыдущим значением, additive прибавляет взвешенную дельту. Углы смешиваются по каналам без приведения к 360°.

### Геометрия и оборудование

Внутри детали `box x y z width height depth` задаёт размеры от начальной точки. У plane одна величина равна нулю. Формы cylinder, prism, cone, frustum, tube, ring, sphere, torus, arc, lathe используют center, axis, radius, height, segments 3…256. Для произвольного отрезка задай from и to. У frustum есть top_radius, у tube и ring thickness, у torus и arc minor_radius и sweep в градусах. `caps false` убирает крышки. Lathe принимает строки `point радиус высота`. Для extrude задай выпуклый контур point в плоскости XY и axis z. Mesh принимает vertex x y z и face с тремя или четырьмя индексами с нуля. `mirror x` отражает относительно локального начала.

`item_slot name [parent]` читает `input displayed_item` и `context fixed` либо другой ItemDisplayContext в нижнем регистре. Предмет вместе с компонентами и переливанием рисует Minecraft. Для самостоятельного объёмного инструмента зарегистрируй `visuals.item(TOOL, "workshop:tool", callback)`, укажи в JSON предмета `{"parent":"builtin/entity"}`. Доступны `using`, `mining`, `context.gui`, `context.first_person_right_hand` и остальные имена ItemDisplayContext. Для отдельных вариантов модели используй видимость частей. Позиции также задаются стандартным JSON display.

У брони можно сохранить ванильную геометрию и задать PAT-текстуры по путям ArmorMaterial. При формате `armor 1` команда `attach имя точка` создаёт узел поверх позы игрока. Варианты head, body, back, belt и left_/right_ с arm, shoulder, forearm, hand, leg, thigh, shin, foot. Сгибы локтей, коленей, запястий и голеностопов описаны в [руководстве 1.2.0](FEATURES-1.1-RU.md). Ось Y игрока направлена вниз. `hide player.head`, `hide armor.body` или `hide armor` меняют видимость. Доступны slim и first_person. В первом лице отрисовываются крепления соответствующей руки в RenderArmEvent. Для предметов, меняющих всю анимацию рук, этот путь может не вызываться. Регистрация экипировки занимает IClientItemExtensions предмета.

### Соединения, мультиблоки, жидкости и эффекты

У connected 1 в link.pate биты 0…5 соответствуют DOWN, UP, NORTH, SOUTH, WEST, EAST. Эталонный сегмент направлен вверх, поворот переносит и UV. `straight model` заменяет узел с двумя противоположными подключениями целой моделью. В примере торцы у открытых сегментов отсутствуют. Можно задать `socket north workshop:block/socket` и передать `machine.north`. Для выбора центра есть `node isolated|end|straight|elbow|tee|cross|junction|five|full ID`. При наличии straight model он имеет приоритет. Диаметры, переходники, стыки, формы поворотов и материалы задаются выбранными моделями.

`new PatStructure().add(0,0,0,"wall").add(1,0,0,"heater").setMaterial("wall","steel").build()` возвращает границы и данные ячеек. Маски outside и seams используют тот же порядок направлений. Учитываются шесть ближайших соседей, включая пустоты внутри полостей. `layout.decorate(PatStructure.rules(text))` формирует список деталей по правилам из трёх строк.

```text
when adjacent heater
    model workshop:block/vent
end
when face north
    model workshop:block/panel
end
```

Поддерживаются exterior, interior, edge, corner, seam, adjacent, role, material и face. Угловая ячейка также удовлетворяет edge. Зарегистрируй модели в ModelEvent.RegisterAdditional и передай список в `PatAssemblyRenderer.decorations`. Progress берётся из PatAssembly.Frame. Порядок добавления задаёт последовательность выдвижения и обратного складывания.

В tank.pate показаны FluidStack, сглаживание уровня, поверхность и экран. Если amount пропущен, берётся `inputName.amount`. Сглаживание задаёт `smoothing` в секундах, animated false сразу меняет уровень. Анимация самой текстуры остаётся у атласа. Экран поддерживает text, value, bar, gauge, indicator, graph, item, image, page. Префикс @ у текста выбирает ключ перевода. Страница задаётся через `visual.set("front.page", 1)`. У графика до 128 отсчётов, значения нормируются так же, как у bar.

Эффекты объявляются в сцене или отдельном файле `visuals/exhaust.patfx`, в последнем случае передай ID с расширением. Rate задаётся в частицах в секунду, lifetime в тиках. Положение и вектор скорости преобразуются матрицей родителя. Эмиттеры машин и сущностей используют стандартные частицы клиента, общий предел 128 за тик. Arc, beam и trail используют непрерывные сетки.

## Ограничения версии 1.2.0

Возможности и проверенные ограничения собраны в [руководстве 1.2.0](FEATURES-1.1-RU.md). Профилирование тысяч машин, общий GPU-инстансинг, сторонние шейдеры, Sodium и Iris требуют отдельных испытаний. Сцены не выполняют Java-код и не меняют блоки мира.
