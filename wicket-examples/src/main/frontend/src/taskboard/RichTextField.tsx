/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import { RichTextEditor } from '@mantine/tiptap';
import { DOMParser as ProseMirrorParser, type Node, type Schema } from '@tiptap/pm/model';
import { useEditor, type Editor } from '@tiptap/react';
import { useEffect } from 'react';
import StarterKit from '@tiptap/starter-kit';
import { useFormState, useFormValue } from '@apache-wicket/islands-react';
import BoardTheme from './BoardTheme';
import 'prosemirror-view/style/prosemirror.css';
import '@mantine/tiptap/styles.css';
import './FormFields.css';

interface TrustedTypePolicyFactory {
	createPolicy(name: string, rules: { createHTML(html: string): string }): {
		createHTML(html: string): string;
	};
}

const policy = (globalThis as { trustedTypes?: TrustedTypePolicyFactory }).trustedTypes
	?.createPolicy('taskboard-rich-text', { createHTML: html => html });

const EMPTY = { type: 'doc', content: [{ type: 'paragraph' }] };

/**
 * The description editor of RichTextField.java. Its value is the editor's HTML, which the server
 * sanitizes: nothing the browser sends is trusted. The editor only offers what the sanitizer keeps
 * (see Descriptions.java), and shows the value the server sends back.
 *
 * The page requires Trusted Types, and tiptap would hand an HTML value to DOMParser as a string.
 * This module parses the value into the editor's document itself, through a policy of its own that
 * is only ever given the value of the server, and loads the editor's CSS from a stylesheet.
 */
export default function RichTextField() {
	const [value, setValue] = useFormValue<string>();
	const { enabled, errors } = useFormState();
	const editor = useEditor({
		extensions: [StarterKit.configure({
			heading: { levels: [3, 4] },
			horizontalRule: false,
			link: { openOnClick: false, HTMLAttributes: { target: null } }
		})],
		content: EMPTY,
		editable: enabled,
		injectCSS: false,
		onUpdate: ({ editor }) => setValue(htmlOf(editor))
	});

	useEffect(() => {
		if (editor && htmlOf(editor) !== (value ?? '')) {
			editor.commands.setContent(parse(editor.schema, value ?? ''), { emitUpdate: false });
		}
	}, [editor, value]);

	return (
		<BoardTheme>
			<div className="rich-text">
				<RichTextEditor editor={editor}>
					<RichTextEditor.Toolbar>
						<RichTextEditor.ControlsGroup>
							<RichTextEditor.Bold />
							<RichTextEditor.Italic />
							<RichTextEditor.Underline />
							<RichTextEditor.Code />
						</RichTextEditor.ControlsGroup>
						<RichTextEditor.ControlsGroup>
							<RichTextEditor.BulletList />
							<RichTextEditor.OrderedList />
							<RichTextEditor.Blockquote />
						</RichTextEditor.ControlsGroup>
						<RichTextEditor.ControlsGroup>
							<RichTextEditor.Link popoverProps={{ withinPortal: false }} />
							<RichTextEditor.Unlink />
						</RichTextEditor.ControlsGroup>
					</RichTextEditor.Toolbar>
					<RichTextEditor.Content />
				</RichTextEditor>
				{errors.length > 0 && (
					<ul className="field-errors">
						{errors.map(error => <li key={error}>{error}</li>)}
					</ul>
				)}
			</div>
		</BoardTheme>
	);
}

function parse(schema: Schema, html: string): Node {
	const template = document.createElement('template');
	template.innerHTML = policy ? policy.createHTML(html) : html;
	return ProseMirrorParser.fromSchema(schema).parse(template.content);
}

function htmlOf(editor: Editor): string {
	return editor.isEmpty ? '' : editor.getHTML();
}
