scoreboard objectives add pingless.cfg dummy
scoreboard objectives add pingless.timer dummy
scoreboard objectives add pingless.stage dummy
scoreboard objectives add pingless.peak dummy
scoreboard objectives add pingless.hits dummy
scoreboard objectives add pingless.age dummy
scoreboard objectives add pingless.tmp dummy

execute unless score #duration_ticks pingless.cfg matches 1.. run scoreboard players set #duration_ticks pingless.cfg 60
execute unless score #decay_mode pingless.cfg matches 0..1 run scoreboard players set #decay_mode pingless.cfg 1
execute unless score #decay_delay pingless.cfg matches 0.. run scoreboard players set #decay_delay pingless.cfg 20
execute unless score #max_blocks pingless.cfg matches 1.. run scoreboard players set #max_blocks pingless.cfg 8
execute unless score #hits_to_break pingless.cfg matches 1.. run scoreboard players set #hits_to_break pingless.cfg 5
scoreboard players set #c10 pingless.cfg 10
scoreboard players set #c0 pingless.cfg 0

tellraw @a[gamemode=creative] ["",{"text":"[PinglessBreak] ","color":"aqua"},{"text":"Datapack loaded. Run ","color":"gray"},{"text":"/function pingless_cracks:help","color":"white"}]
