scoreboard players set #nucleus.timestop nucleus.dummy 1

execute store result score #nucleus.doDaylightCycle nucleus.dummy run gamerule minecraft:advance_time
execute store result score #nucleus.doWeatherCycle nucleus.dummy run gamerule minecraft:advance_weather
execute store result score #nucleus.randomTickSpeed nucleus.dummy run gamerule minecraft:random_tick_speed

gamerule minecraft:advance_time false
gamerule minecraft:advance_weather false
gamerule minecraft:random_tick_speed 0
