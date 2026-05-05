kill @e[tag=!smithed.entity,limit=1,type=minecraft:item,distance=..5,nbt={Age:0s,Item:{id:"minecraft:dropper",tag:[custom_name='{"translate":"block.manic.gate_trap.name","font":"manic:technical"}']}}]
particle item dropper[custom_model_data={floats:[8360016.0f]}] ~ ~0.4 ~ 0.4 0.4 0.4 0.07 70 normal
function manic:block/technical/dropper_updating/undo
fill ~ ~1 ~ ~ ~9 ~ air replace barrier
kill @s
