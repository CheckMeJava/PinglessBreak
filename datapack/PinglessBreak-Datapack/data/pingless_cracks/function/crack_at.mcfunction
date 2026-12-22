# Macro helper: /function pingless_cracks:crack_at {stage:5}
$scoreboard players set #new_stage pingless.tmp $(stage)
execute align xyz positioned ~0.5 ~0.5 ~0.5 run function pingless_cracks:upsert_crack_here
