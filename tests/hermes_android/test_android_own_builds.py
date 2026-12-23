import pytest

from scripts.verify_android_own_builds import SENSITIVE, check

BADGING = "package: name='com.mobilefork.hermesagent' versionCode='7' versionName='1.0' platformBuildVersionName='16'\n"
CERTIFICATE = f"Signer #1 certificate DN: CN=Hermes Agent\nSigner #1 certificate SHA-256 digest: {'a' * 64}\n"


def test_each_build_has_its_own_accesses():
    assert check("s", BADGING, "", CERTIFICATE, standard=True) == ("1.0 (7)", "a" * 64)
    assert check("f", BADGING, " ".join(SENSITIVE), CERTIFICATE, standard=False)
    for word in SENSITIVE:
        with pytest.raises(ValueError, match="Standard build declares"):
            check("s", BADGING, word, CERTIFICATE, standard=True)
    with pytest.raises(ValueError, match="lost"):
        check("f", BADGING, SENSITIVE[0], CERTIFICATE, standard=False)


def test_debug_builds_and_debug_keys_are_refused():
    with pytest.raises(ValueError, match="debug build"):
        check("s", BADGING + "application-debuggable\n", "", CERTIFICATE, standard=True)
    with pytest.raises(ValueError, match="debug key"):
        check("s", BADGING, "", CERTIFICATE.replace("Hermes Agent", "Android Debug"), standard=True)
    with pytest.raises(ValueError, match="signing key"):
        check("s", BADGING, "", "", standard=True)
