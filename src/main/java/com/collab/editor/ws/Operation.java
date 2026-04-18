package com.collab.editor.ws;

public class Operation {

    private String type;
    private int position;
    private String text;
    private Integer length;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public Integer getLength() {
        return length;
    }

    public void setLength(Integer length) {
        this.length = length;
    }

    public Operation copy() {
        Operation op = new Operation();
        op.setType(type);
        op.setPosition(position);
        op.setText(text);
        op.setLength(length);
        return op;
    }
}
