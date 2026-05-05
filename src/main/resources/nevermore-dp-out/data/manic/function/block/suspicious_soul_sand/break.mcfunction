execute positioned ~ ~1 ~ run kill @e[type=minecraft:item_display,tag=manic.suspicious_soul_sand_item,distance=..0.05,sort=nearest,limit=1]
kill @s
particle item structure_block[custom_model_data={floats:[8360055.0f]}] ~ ~0.4 ~ 0.4 0.4 0.4 0.07 70 normal
playsound manic:block.suspicious_soul_sand.break block @a[distance=..16]
