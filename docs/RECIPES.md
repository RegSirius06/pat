# Seven tested source files · Семь проверяемых примеров

Use the paths above each code block relative to `src/main/resources/`. Replace `factory` with the namespace of your mod, including references inside the files. Each `gradle build` validates these listings and compiles the assets in temporary storage. No example assets enter the published JAR.

Пути указаны от `src/main/resources/`. Замени `factory` на ID своего мода и обнови ссылки внутри файлов. Для предметов и блоков нужна регистрация в коде мода. Исходники ниже можно проверить командой `java -jar pat-core-1.2.0.jar validate src/main/resources`.

## 1 · Animated indicator / Индикатор

`assets/factory/textures/item/meter.pat`

```pat assets/factory/textures/item/meter.pat
pat 2
size 16 16
background none
animation 4 5
rect 2 2 13 13 #1C2832
outline 2 2 13 13 #87A0AE
line 7 9 5+t*2 5 #FFA145
pixel 7 9 #FFE1B7
```

An ordinary item model at `assets/factory/models/item/meter.json` can use this texture. Для четырёх кадров PAT также создаёт `meter.png.mcmeta`. В модели указывается только имя текстуры.

```json
{"parent":"minecraft:item/generated","textures":{"layer0":"factory:item/meter"}}
```

## 2 · Sibling textures / Материалы

`assets/factory/textures/block/metals.patv`

```pat assets/factory/textures/block/metals.patv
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

The rows produce `factory:block/steel`, `factory:block/copper` and `factory:block/iron`. Каждую текстуру можно использовать отдельно.

## 3 · Inherited shape / Наследуемая форма

`assets/factory/models/block/motor.patm`

```pat assets/factory/models/block/motor.patm
patm 2
model Base
    texture shell factory:block/steel
    texture particle #shell
    element plate 1 0 2 15 3 14
        collision true
        faces #shell
    end
end
model Motor extends Base
    override texture shell factory:block/copper
    element trim 2 3 3 14 4 13
        faces #shell
    end
end
export Motor
```

Only the base plate contributes to `PatShapes.load("factory", "block/motor")`. После переопределения обе детали медные. Столкновение задаёт нижняя плита, верхняя полоска декоративная.

## 4–5 · Connected surfaces / Стыкуемые корпуса

`assets/factory/patlib/casings.patlib`

```pat assets/factory/patlib/casings.patlib
patlib 3 connected
material Steel
    color base #84929C
    color edge #39434D
end
material Copper extends Steel
    color base #B97B51
end
abstract texture Casing
    size 16 16
    param material skin = Steel
    background skin.base
    private layer edges
        if joined_left==0
            line 0 0 0 15 skin.edge
        end
        if joined_right==0
            line 15 0 15 15 skin.edge
        end
        if joined_top==0
            line 0 0 15 0 skin.edge
        end
        if joined_bottom==0
            line 0 15 15 15 skin.edge
        end
    end
end
```

`assets/factory/blockstates/casings.patv`

```pat assets/factory/blockstates/casings.patv
variants 1
variant steel_casing Steel
variant copper_casing Copper
source
patc 2
include ../patlib/casings.patlib
extends Casing
set skin @material@
```

Register `steel_casing` and `copper_casing` with the same [connection family](MIXED-MATERIALS.md). У стыкуемых соседей исчезает общая кромка. Каждый корпус сохраняет собственную палитру. Общий контроллер машины создаёт мод, которому принадлежат блоки.

## 6 · Composition / Наложение

`assets/factory/textures/item/status.pat`

```pat assets/factory/textures/item/status.pat
pat 4
size 16 16
background #26323C
image lamp
pat 1
size 2 2
background #66FFAA
endimage
paste lamp 4 4 scale 4 opacity 180
```

The 2×2 source becomes an 8×8 inset. Прозрачность применяется при наложении.

## 7 · Motion / Движение

`assets/factory/rigs/lift.patrig`

```pat assets/factory/rigs/lift.patrig
patrig 1
input progress 0
part lift root factory:block/motor
    translate 0 1 0 clamp progress
        key 0 0 smooth
        key 1 8 smooth
    end
end
```

Register the model with the client as described in [RIGS.md](RIGS.md). Передай в `progress` число от 0 до 1. Модель поднимется на половину блока. Для изменения физической формы во время движения нужна логика самого мода.
