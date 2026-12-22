scoreboard players add @s pingless.age 1
scoreboard players remove @s pingless.timer 1

execute if score @s pingless.timer <= #c0 pingless.cfg run kill @s
execute if score @s pingless.timer <= #c0 pingless.cfg run return 0

# HOLD mode (0): keep peak stage until timer hits 0
execute if score #decay_mode pingless.cfg matches 0 run return 0

# FADE mode (1): hold for decay_delay, then fade linearly to 0
scoreboard players operation #elapsed pingless.tmp = #duration_ticks pingless.cfg
scoreboard players operation #elapsed pingless.tmp -= @s pingless.timer
execute if score #elapsed pingless.tmp <= #decay_delay pingless.cfg run return 0

scoreboard players operation #fade_win pingless.tmp = #duration_ticks pingless.cfg
scoreboard players operation #fade_win pingless.tmp -= #decay_delay pingless.cfg
execute if score #fade_win pingless.tmp <= #c0 pingless.cfg run return 0

scoreboard players operation #new_stage pingless.tmp = @s pingless.peak
scoreboard players operation #new_stage pingless.tmp *= @s pingless.timer
scoreboard players operation #new_stage pingless.tmp /= #fade_win pingless.tmp

execute unless score #new_stage pingless.tmp = @s pingless.stage run function pingless_cracks:apply_stage
