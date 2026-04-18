package com.collab.editor.ws;

public final class OTEngine {

    private OTEngine() {
    }

    public static Operation transform(Operation incoming, Operation appliedBefore, String incomingUserId, String appliedUserId) {
        if (incoming == null || appliedBefore == null) {
            return incoming;
        }

        String t1 = incoming.getType();
        String t2 = appliedBefore.getType();

        if ("insert".equals(t1) && "insert".equals(t2)) {
            return transformInsertInsert(incoming, appliedBefore, incomingUserId, appliedUserId);
        }
        if ("delete".equals(t1) && "delete".equals(t2)) {
            return transformDeleteDelete(incoming, appliedBefore);
        }
        if ("insert".equals(t1) && "delete".equals(t2)) {
            return transformInsertDelete(incoming, appliedBefore);
        }
        if ("delete".equals(t1) && "insert".equals(t2)) {
            return transformDeleteInsert(incoming, appliedBefore);
        }
        return incoming;
    }

    private static Operation transformInsertInsert(Operation incoming, Operation appliedBefore, String incomingUserId, String appliedUserId) {
        Operation out = incoming.copy();
        int shift = safeLength(appliedBefore.getText());
        if (appliedBefore.getPosition() < out.getPosition()) {
            out.setPosition(out.getPosition() + shift);
        } else if (appliedBefore.getPosition() == out.getPosition()) {
            boolean incomingAfter = incomingUserId != null && appliedUserId != null && incomingUserId.compareTo(appliedUserId) > 0;
            if (incomingAfter) {
                out.setPosition(out.getPosition() + shift);
            }
        }
        return out;
    }

    private static Operation transformDeleteDelete(Operation incoming, Operation appliedBefore) {
        Operation out = incoming.copy();
        int aStart = out.getPosition();
        int aEnd = aStart + safeLength(out.getLength());
        int bStart = appliedBefore.getPosition();
        int bEnd = bStart + safeLength(appliedBefore.getLength());

        if (bEnd <= aStart) {
            out.setPosition(aStart - (bEnd - bStart));
            return out;
        }
        if (aEnd <= bStart) {
            return out;
        }

        int overlapStart = Math.max(aStart, bStart);
        int overlapEnd = Math.min(aEnd, bEnd);
        int overlap = Math.max(0, overlapEnd - overlapStart);

        int newLength = safeLength(out.getLength()) - overlap;
        int shift = Math.max(0, Math.min(aStart, bEnd) - bStart);
        int newPos = aStart - shift;

        out.setPosition(Math.max(0, newPos));
        out.setLength(Math.max(0, newLength));
        return out;
    }

    private static Operation transformInsertDelete(Operation incoming, Operation appliedBefore) {
        Operation out = incoming.copy();
        int bStart = appliedBefore.getPosition();
        int bLen = safeLength(appliedBefore.getLength());
        int bEnd = bStart + bLen;

        if (out.getPosition() <= bStart) {
            return out;
        }
        if (out.getPosition() >= bEnd) {
            out.setPosition(out.getPosition() - bLen);
        } else {
            out.setPosition(bStart);
        }
        return out;
    }

    private static Operation transformDeleteInsert(Operation incoming, Operation appliedBefore) {
        Operation out = incoming.copy();
        int aStart = out.getPosition();
        int aEnd = aStart + safeLength(out.getLength());
        int bPos = appliedBefore.getPosition();
        int bLen = safeLength(appliedBefore.getText());

        if (bPos <= aStart) {
            out.setPosition(aStart + bLen);
            return out;
        }
        if (bPos >= aEnd) {
            return out;
        }

        out.setLength(safeLength(out.getLength()) + bLen);
        return out;
    }

    private static int safeLength(String text) {
        return text == null ? 0 : text.length();
    }

    private static int safeLength(Integer length) {
        return length == null ? 0 : Math.max(0, length);
    }
}
