	// Host-only request. This method replaces the entire normal Files / retry loop.
	async *request(options, connection, signal, activity, auxiliary) {
		const transient = auxiliary.screenImage
		if (transient !== undefined) verifySingleFrame(transient)
		const { messages, versions } = transient === undefined
			? { messages: options.messages, versions: new Map() }
			: prepareCompanionScreenImage(options.messages, connection, options.model, transient)
		try {
			const body = serialize(options, connection, messages, versions)
			const auth = await this.dependencies.resolveAuth(connection, connection.baseURL)
			const url = messagesApiRoot(connection.baseURL) + '/messages'
			const init = {
				method:'POST', signal, body:JSON.stringify(body), redirect:'error',
				headers: {
					...attributionHeaders(), 'anthropic-version':'2023-06-01',
					'content-type':'application/json', accept:'text/event-stream',
					'x-deepseek-harness-user-id':this.dependencies.resolveUserId(), ...auth.headers
				}
			}
			// Exactly one guarded call. HTTP errors never reach the translator.
			const response = await companionAuxiliaryFetch(auxiliary, url, init)
			const events = await inspectEvents(parseSse(response.body, activity, auxiliary), options.model)
			signal.throwIfAborted()
			yield* translate(events, options.model, auxiliary)
		} finally {
			for (const version of versions.values()) version.data.fill(0)
			versions.clear()
			auxiliary.screenImage = undefined
		}
	}
