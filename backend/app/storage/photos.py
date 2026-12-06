"""Normalize and store images in a private local development directory."""

import os
from collections.abc import Iterator
from dataclasses import dataclass
from io import BytesIO
from os import close, fdopen, fsync
from os import open as open_fd
from pathlib import Path
from re import fullmatch
from stat import S_ISDIR
from tempfile import NamedTemporaryFile
from typing import BinaryIO
from uuid import UUID, uuid4

from PIL import Image, ImageOps

MAX_UPLOAD_BYTES = 10 * 1024 * 1024
MAX_INPUT_PIXELS = 12_000_000
MAX_IMAGE_SIDE = 1600
MAX_THUMBNAIL_SIDE = 400
IMAGE_CONTENT_TYPES = {"JPEG": "image/jpeg", "PNG": "image/png"}


class InvalidPhoto(ValueError):
    pass


class PhotoTooLarge(InvalidPhoto):
    pass


@dataclass(frozen=True, repr=False)
class NormalizedPhoto:
    image: bytes
    thumbnail: bytes


def normalize_photo(source: BinaryIO, media_type: str) -> NormalizedPhoto:
    raw = source.read(MAX_UPLOAD_BYTES + 1)
    if len(raw) > MAX_UPLOAD_BYTES:
        raise PhotoTooLarge("Photo byte limit exceeded.")
    if media_type not in IMAGE_CONTENT_TYPES.values():
        raise InvalidPhoto("Unsupported image content type.")

    try:
        with Image.open(BytesIO(raw), formats=("JPEG", "PNG")) as decoded:
            if decoded.width * decoded.height > MAX_INPUT_PIXELS:
                raise PhotoTooLarge("Photo dimensions exceed the pixel limit.")
            if IMAGE_CONTENT_TYPES.get(decoded.format) != media_type:
                raise InvalidPhoto("Image content type does not match file contents.")
            if getattr(decoded, "is_animated", False):
                raise InvalidPhoto("An uploaded photo must contain one frame.")
            with ImageOps.exif_transpose(decoded) as oriented:
                oriented.thumbnail(
                    (MAX_IMAGE_SIDE, MAX_IMAGE_SIDE), Image.Resampling.LANCZOS
                )
                with oriented.convert("RGBA") as foreground:
                    pixels = Image.new("RGB", foreground.size, "white")
                    pixels.paste(foreground, mask=foreground.getchannel("A"))
            with pixels:
                image = _jpeg_bytes(pixels)
                pixels.thumbnail(
                    (MAX_THUMBNAIL_SIDE, MAX_THUMBNAIL_SIDE), Image.Resampling.LANCZOS
                )
                return NormalizedPhoto(image, _jpeg_bytes(pixels))
    except Image.DecompressionBombError as error:
        raise PhotoTooLarge("Photo dimensions exceed the pixel limit.") from error
    except (OSError, SyntaxError) as error:
        raise InvalidPhoto("Image could not be decoded.") from error


def _jpeg_bytes(pixels: Image.Image) -> bytes:
    with BytesIO() as buffer:
        pixels.save(buffer, format="JPEG", quality=86)
        return buffer.getvalue()


class LocalPhotoStore:
    def __init__(self, root: Path) -> None:
        if not hasattr(os, "O_NOFOLLOW") or not hasattr(os, "O_DIRECTORY"):
            raise ValueError("Use the Linux container for local photo storage.")
        if not root.is_absolute():
            raise ValueError("Photo storage must use an absolute private directory.")
        metadata = root.lstat()
        if not S_ISDIR(metadata.st_mode) or metadata.st_mode & 0o077:
            raise ValueError(
                "Photo storage directory must be private and not a symlink."
            )
        self.root = root

    def _path(self, key: UUID, thumbnail: bool) -> Path:
        name = f"{key.hex}-thumb.jpg" if thumbnail else f"{key.hex}.jpg"
        return self.root / name

    def write(self, photo: NormalizedPhoto) -> UUID:
        key = uuid4()
        try:
            self._write_file(self._path(key, False), photo.image)
            self._write_file(self._path(key, True), photo.thumbnail)
            directory = open_fd(self.root, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
            try:
                fsync(directory)
            finally:
                close(directory)
        except OSError:
            self.delete(key)
            raise
        return key

    def open(self, key: UUID, *, thumbnail: bool = False) -> BinaryIO:
        return fdopen(
            open_fd(self._path(key, thumbnail), os.O_RDONLY | os.O_NOFOLLOW), "rb"
        )

    def keys(self) -> Iterator[UUID]:
        seen = set()
        for entry in self.root.iterdir():
            match = fullmatch(r"([0-9a-f]{32})(?:-thumb)?\.jpg", entry.name)
            if match is not None:
                key = UUID(hex=match[1])
                if key not in seen:
                    seen.add(key)
                    yield key

    def abandoned_staging_files(self) -> list[Path]:
        return [
            entry
            for entry in self.root.iterdir()
            if fullmatch(r"\.photo-[a-z0-9_]{8}", entry.name)
        ]

    def delete(self, key: UUID) -> None:
        self._path(key, False).unlink(missing_ok=True)
        self._path(key, True).unlink(missing_ok=True)

    def _write_file(self, destination: Path, data: bytes) -> None:
        with NamedTemporaryFile(
            dir=self.root, prefix=".photo-", delete=False
        ) as staged:
            temporary = Path(staged.name)
            try:
                staged.write(data)
                staged.flush()
                fsync(staged.fileno())
                temporary.replace(destination)
            finally:
                temporary.unlink(missing_ok=True)
