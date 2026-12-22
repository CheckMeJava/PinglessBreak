scoreboard players set #broke pingless.tmp 1
scoreboard players set @s pingless.hits 0
execute positioned ~ ~0.5 ~ align xyz positioned ~0.5 ~0.5 ~0.5 run kill @e[type=item_display,tag=pc_crack,distance=..0.4]
execute positioned ~ ~0.5 ~ if block ~ ~ ~ #pingless_cracks:tracked_blocks run setblock ~ ~ ~ minecraft:air destroy
kill @s
