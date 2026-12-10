#!/usr/bin/env python3
"""Generate the offline administrative-name index from the pinned N03 GeoJSON."""
import argparse
import gzip
import hashlib
import json
import struct
from pathlib import Path

from shapely.geometry import shape

PREFECTURES_SHA = 'c823cde901bb077cd3f861632bbcdd3676283d9e6f30c76b0d0fab330ebf157e'
CITIES_SHA = 'f1ddca348115553297ada27271543e7515fde8d80d279931a83c2c1e66b91924'
COORDINATE_SCALE = 10_000


def read_features(path, expected_hash):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected_hash:
        raise ValueError(f'Unexpected dataset checksum: {path}')
    return json.loads(data)['features']


def entries(features, name_for):
    for feature in features:
        geometry = shape(feature['geometry']).simplify(0.001, preserve_topology=True)
        polygons = list(geometry.geoms) if geometry.geom_type == 'MultiPolygon' else [geometry]
        rings = [
            [[round(degree * COORDINATE_SCALE) for point in ring.coords[:-1] for degree in point]
             for ring in (polygon.exterior, *polygon.interiors)]
            for polygon in polygons
        ]
        if rings and feature['properties'].get('N03_NAME') not in ['所属未定地', '境界未定地']:
            yield name_for(feature['properties']), [round(value * COORDINATE_SCALE) for value in geometry.bounds], rings


def city_name(properties):
    return f"{properties['N03_001']}{properties['N03_NAME']}"


def signed_variable(value):
    encoded = (value << 1) ^ (value >> 31)
    while encoded > 0x7F:
        yield (encoded & 0x7F) | 0x80
        encoded >>= 7
    yield encoded


def store_geometry(polygons, west, south):
    data = bytearray(struct.pack('>H', len(polygons)))
    for polygon in polygons:
        data.extend(struct.pack('>H', len(polygon)))
        for ring in polygon:
            data.extend(struct.pack('>H', len(ring) // 2))
            previous = [west, south]
            for index, value in enumerate(ring):
                axis = index % 2
                data.extend(signed_variable(value - previous[axis]))
                previous[axis] = value
    return data


def encode(index):
    yield b'JPA1'
    for areas in index:
        yield struct.pack('>H', len(areas))
        for name, bounds, polygons in areas:
            label = name.encode('utf-8')
            geometry = store_geometry(polygons, *bounds[:2])
            yield struct.pack('>B', len(label))
            yield label
            yield struct.pack('>iiiiI', *bounds, len(geometry))
            yield geometry


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('prefectures', type=Path)
    parser.add_argument('cities', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    index = [
        list(entries(read_features(args.prefectures, PREFECTURES_SHA), lambda item: item['N03_001'])),
        list(entries(read_features(args.cities, CITIES_SHA), city_name)),
    ]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    data = b''.join(encode(index))
    args.output.write_bytes(gzip.compress(data, compresslevel=9, mtime=0))


if __name__ == '__main__':
    main()
