# Detect left-clicks on tagged ore node interaction entities
execute as @e[type=interaction,tag=pc_node] if data entity @s attack at @s run function pingless_cracks:node_hit

# Update active persistent crack displays
execute as @e[type=item_display,tag=pc_crack] run function pingless_cracks:update_crack
