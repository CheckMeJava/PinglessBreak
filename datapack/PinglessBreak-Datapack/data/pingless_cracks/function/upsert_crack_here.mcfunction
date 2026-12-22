# Remove any existing crack display at this block so we never stack duplicates
execute as @e[type=item_display,tag=pc_crack,distance=..0.4] run kill @s

# Enforce max_blocks cap (evict oldest crack display if limit reached)
execute store result score #count pingless.tmp if entity @e[type=item_display,tag=pc_crack]
execute if score #count pingless.tmp >= #max_blocks pingless.cfg run function pingless_cracks:evict_oldest

summon item_display ~ ~ ~ {Tags:["pc_crack","pc_new"],item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"pingless_cracks:crack_0"}},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.005f,1.005f,1.005f]},billboard:"fixed"}
scoreboard players operation @e[type=item_display,tag=pc_new,limit=1] pingless.timer = #duration_ticks pingless.cfg
scoreboard players operation @e[type=item_display,tag=pc_new,limit=1] pingless.peak = #new_stage pingless.tmp
scoreboard players set @e[type=item_display,tag=pc_new,limit=1] pingless.stage -1
scoreboard players set @e[type=item_display,tag=pc_new,limit=1] pingless.age 0
execute as @e[type=item_display,tag=pc_new,limit=1] run function pingless_cracks:apply_stage
tag @e[type=item_display,tag=pc_new] remove pc_new
