"""Builds the 3D bodies of the living avatars into app/src/main/res/raw/avatar_*.bin.

    python3 android/tools/avatars/build.py [puf volt miri ...]

Needs numpy. Every body is modelled standing with its arms held out, and carries what the app's renderer
(ui/agents/AvatarRenderer.kt) asks of it: for each point its bones, which way its fur lies and how long it is, and how
much light reaches it. Bones are numbered as in AvatarRig.kt, materials as in avatar_solid_fragment.glsl. The soft ones
are in plush.py and company.py, the robot in robot.py.
"""

import sys

import company
import plush
import robot

MAKERS = {"volt": robot.volt, **{make.__name__: make for make in plush.ALL + company.ALL}}

if __name__ == "__main__":
    for name in sys.argv[1:] or MAKERS:
        MAKERS[name]().write()
