scoreboard players operation @s pingless.stage = #new_stage pingless.tmp
execute if score @s pingless.stage matches ..-1 run kill @s
execute if score @s pingless.stage matches 0 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_0"
execute if score @s pingless.stage matches 1 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_1"
execute if score @s pingless.stage matches 2 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_2"
execute if score @s pingless.stage matches 3 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_3"
execute if score @s pingless.stage matches 4 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_4"
execute if score @s pingless.stage matches 5 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_5"
execute if score @s pingless.stage matches 6 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_6"
execute if score @s pingless.stage matches 7 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_7"
execute if score @s pingless.stage matches 8 run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_8"
execute if score @s pingless.stage matches 9.. run data modify entity @s item.components."minecraft:item_model" set value "pingless_cracks:crack_9"
