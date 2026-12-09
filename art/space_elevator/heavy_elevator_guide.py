"""Shared metre coordinates for the heavy cabin, its rails, and terminal hardware."""

from math import pi


# The order matches ElevatorTrips so preview cabin types occupy the game lanes.
LANES = ((41, 17, -pi / 2), (17, 41, 0), (-17, 41, 0), (-41, 17, pi / 2),
         (-41, -17, pi / 2), (-17, -41, pi), (17, -41, pi), (41, -17, -pi / 2))
RAIL_COLUMNS = (-5.5, 5.5)
RAIL_SPINE = -10.55
RAIL_WEAR = -10.16
RAIL_WEAR_SIZE = (1.70, .32)
RAIL_CONTACT = RAIL_WEAR + RAIL_WEAR_SIZE[1] / 2
TRACTION_RIBBON = -11.0
MAIN_BUNDLE_COLUMNS = (-8, 8)
