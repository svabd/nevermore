execute store result score #feedback nucleus.dummy run gamerule minecraft:send_command_feedback
gamerule minecraft:send_command_feedback false
execute if score #feedback nucleus.dummy matches 1.. run schedule function nucleus:entity/player/commands/no_feedback/scheduled 1t
