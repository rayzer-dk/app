#!/usr/bin/env python3
"""Verify load segment alignment from llvm-readelf -lW output."""
import pathlib
import sys

def verify(report):
    count=0
    for line in report.splitlines():
        fields=line.split()
        if not fields or fields[0]!="LOAD":
            continue
        if len(fields)<8:
            raise ValueError("Malformed LOAD segment")
        offset, address, alignment=map(lambda x:int(x,16),(fields[1],fields[2],fields[-1]))
        if alignment<16384 or alignment & (alignment-1):
            raise ValueError("LOAD alignment is not a power of two of at least 16 KiB")
        if (offset-address)%alignment:
            raise ValueError("LOAD offset and address are incongruent")
        count+=1
    if not count:
        raise ValueError("No LOAD segments found")
    return count

if __name__=="__main__":
    print("ELF_16K_ALIGNMENT_OK",verify(pathlib.Path(sys.argv[1]).read_text()))
