scoreboard players set #max_age pingless.tmp -1
execute as @e[type=item_display,tag=pc_crack] if score @s pingless.age > #max_age pingless.tmp run scoreboard players operation #max_age pingless.tmp = @s pingless.age
execute as @e[type=item_display,tag=pc_crack] if score @s pingless.age = #max_age pingless.tmp run tag @s add pc_evict
kill @e[type=item_display,tag=pc_evict,limit=1]
tag @e[type=item_display,tag=pc_evict] remove pc_evict
