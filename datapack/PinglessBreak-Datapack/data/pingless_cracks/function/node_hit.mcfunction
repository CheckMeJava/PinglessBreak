data remove entity @s attack
scoreboard players add @s pingless.hits 1
scoreboard players set #broke pingless.tmp 0

# Compute stage 0..9 from hits / hits_to_break
scoreboard players operation #new_stage pingless.tmp = @s pingless.hits
scoreboard players operation #new_stage pingless.tmp *= #c10 pingless.cfg
scoreboard players operation #new_stage pingless.tmp /= #hits_to_break pingless.cfg
scoreboard players remove #new_stage pingless.tmp 1
execute if score #new_stage pingless.tmp matches ..-1 run scoreboard players set #new_stage pingless.tmp 0
execute if score #new_stage pingless.tmp matches 10.. run scoreboard players set #new_stage pingless.tmp 9

# Check if node finished breaking
execute if score @s pingless.hits >= #hits_to_break pingless.cfg run function pingless_cracks:node_break
execute if score #broke pingless.tmp matches 1 run return 0

# Node entity sits at y-0.005, so offset +0.5 before align xyz to hit the exact ore block center.
playsound minecraft:block.stone.hit block @a ~ ~0.5 ~ 0.6 1.0
execute positioned ~ ~0.5 ~ align xyz positioned ~0.5 ~0.5 ~0.5 run function pingless_cracks:upsert_crack_here
