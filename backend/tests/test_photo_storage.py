import os
from io import BytesIO
from pathlib import Path

import pytest
from PIL import Image

from app.storage.photos import (
    InvalidPhoto,
    LocalPhotoStore,
    PhotoTooLarge,
    normalize_photo,
)


def jpeg(size=(24, 16)):
    output = BytesIO()
    tags = Image.Exif()
    tags[274] = 6
    tags[315] = "synthetic fixture"
    with Image.new("RGB", size, "blue") as source:
        source.save(output, format="JPEG", exif=tags)
    output.seek(0)
    return output


def test_normalization_rotates_limits_and_removes_metadata():
    photo = normalize_photo(jpeg((3200, 1200)), "image/jpeg")
    for member, size in [(photo.image, (600, 1600)), (photo.thumbnail, (150, 400))]:
        with Image.open(BytesIO(member)) as image:
            assert image.size == size
            assert image.format == "JPEG"
            assert not image.getexif()
            assert "icc_profile" not in image.info


def test_normalization_rejects_invalid_content_and_limits(monkeypatch):
    with pytest.raises(InvalidPhoto):
        normalize_photo(BytesIO(b"plain text"), "image/jpeg")
    with pytest.raises(InvalidPhoto):
        normalize_photo(jpeg(), "image/png")
    with pytest.raises(InvalidPhoto):
        normalize_photo(jpeg(), "image/gif")
    monkeypatch.setattr("app.storage.photos.MAX_INPUT_PIXELS", 100)
    with pytest.raises(PhotoTooLarge):
        normalize_photo(jpeg(), "image/jpeg")
    monkeypatch.setattr("app.storage.photos.MAX_UPLOAD_BYTES", 10)
    with pytest.raises(PhotoTooLarge):
        normalize_photo(jpeg(), "image/jpeg")


@pytest.mark.skipif(os.name != "posix", reason="requires POSIX private permissions")
def test_private_storage_round_trip_and_deletion(tmp_path: Path):
    root = tmp_path / "photos"
    root.mkdir(mode=0o700)
    gallery = LocalPhotoStore(root)
    payload = normalize_photo(jpeg(), "image/jpeg")
    key = gallery.write(payload)
    files = sorted(root.iterdir())
    assert len(files) == 2
    assert all(entry.stat().st_mode & 0o077 == 0 for entry in files)
    with gallery.open(key) as image, gallery.open(key, thumbnail=True) as thumb:
        assert image.read() == payload.image
        assert thumb.read() == payload.thumbnail
    gallery.delete(key)
    gallery.delete(key)
    assert not list(root.iterdir())


@pytest.mark.skipif(os.name != "posix", reason="requires POSIX private permissions")
def test_storage_rejects_public_and_symlink_directories(tmp_path: Path):
    public = tmp_path / "public"
    public.mkdir()
    public.chmod(0o755)
    with pytest.raises(ValueError):
        LocalPhotoStore(public)
    with pytest.raises(ValueError):
        LocalPhotoStore(Path("relative"))
    link = tmp_path / "link"
    link.symlink_to(tmp_path, target_is_directory=True)
    with pytest.raises(ValueError):
        LocalPhotoStore(link)
