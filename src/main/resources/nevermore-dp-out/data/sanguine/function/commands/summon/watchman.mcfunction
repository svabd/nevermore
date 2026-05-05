execute if entity @s[type=minecraft:player] run scoreboard players set #persistent sanguine.dummy 1
execute summon wandering_trader run function sanguine:entity/watchman/initiate

execute store result score #debug sanguine.dummy run gamerule minecraft:send_command_feedback
execute if score #debug sanguine.dummy matches 1 run tellraw @s {"translate":"commands.summon.success","with": [{"translate":"entity.sanguine.watchman"}]}
execute if entity @s[type=minecraft:player] run function nucleus:entity/player/commands/no_feedback/main
