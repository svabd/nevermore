execute store result score #sendCommandFeedback jolted.dummy run gamerule minecraft:send_command_feedback
gamerule minecraft:send_command_feedback false
execute if score #sendCommandFeedback jolted.dummy matches 1.. run schedule function jolted:entity/player/gamerules/no_feedback/scheduled 1t
